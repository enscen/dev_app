package com.utcbase64.remotehost

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

class RemoteHostService : Service() {

    companion object {
        const val ACTION_START = "com.utcbase64.remotehost.START"
        const val ACTION_STOP = "com.utcbase64.remotehost.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
    }

    private val channelId = "remote_host_channel"
    private val notificationId = 88
    private val tag = "RemoteHostService"
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var transport: WsFrameTransport? = null
    private val encoding = AtomicBoolean(false)
    private var targetWidth = 720
    private var targetHeight = 1280
    private var fps = 15
    private var jpegQuality = 55
    private var frameIntervalMs = 66L
    private var lastFrameAt = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRemote()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> startRemote(intent)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startRemote(intent: Intent) {
        stopRemote()
        loadSettings()
        try {
            val notification = createNotification("Streaming screen to remote viewer")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(notificationId, notification)
            }
        } catch (e: Exception) {
            Log.e(tag, "startForeground failed", e)
            stopSelf()
            return
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        } ?: run {
            Log.e(tag, "Missing MediaProjection result data")
            stopSelf()
            return
        }

        transport = WsFrameTransport(URI(getRelayUrl()), ::handleControlMessage).also { it.connect() }
        captureThread = HandlerThread("remote-capture", Thread.NORM_PRIORITY + 1).also { it.start() }
        captureHandler = Handler(captureThread!!.looper)

        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        mediaProjection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (e: Exception) {
            Log.e(tag, "getMediaProjection failed", e)
            stopRemote()
            stopSelf()
            return
        }
        mediaProjection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopRemote()
            }
        }, captureHandler)

        val metrics = currentMetrics()
        val size = calculateTargetSize(metrics.widthPixels, metrics.heightPixels)
        targetWidth = size.first
        targetHeight = size.second

        try {
            imageReader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 3).apply {
                setOnImageAvailableListener({ reader -> onImageAvailable(reader) }, captureHandler)
            }
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "AndroidRemoteScreenHost",
                targetWidth,
                targetHeight,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                captureHandler
            )
        } catch (e: Exception) {
            Log.e(tag, "createVirtualDisplay failed", e)
            stopRemote()
            stopSelf()
            return
        }
        transport?.sendText("HELLO $targetWidth $targetHeight $fps $jpegQuality")
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        fps = prefs.getInt(SettingsStore.KEY_FPS, 15).coerceIn(5, 30)
        jpegQuality = prefs.getInt(SettingsStore.KEY_JPEG_QUALITY, 55).coerceIn(35, 90)
        frameIntervalMs = max(16L, 1000L / fps)
    }

    private fun getRelayUrl(): String {
        val saved = getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
            .getString(SettingsStore.KEY_RELAY_URL, "")
            ?.trim()
            ?.trimEnd('\\')
            .orEmpty()
        return if (saved.isNotEmpty()) saved else "ws://127.0.0.1:8765/remote"
    }

    private fun onImageAvailable(reader: ImageReader) {
        val now = System.currentTimeMillis()
        if (now - lastFrameAt < frameIntervalMs || !encoding.compareAndSet(false, true)) {
            reader.acquireLatestImage()?.close()
            return
        }
        val image = reader.acquireLatestImage()
        if (image == null) {
            encoding.set(false)
            return
        }
        lastFrameAt = now
        captureHandler?.post {
            try {
                encodeAndSend(image)
            } finally {
                image.close()
                encoding.set(false)
            }
        }
    }

    private fun encodeAndSend(image: Image) {
        try {
            val plane = image.planes[0]
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val rowPadding = rowStride - pixelStride * targetWidth
            val bitmapWidth = targetWidth + rowPadding / pixelStride
            val bitmap = Bitmap.createBitmap(bitmapWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(plane.buffer.rewinded())
            val cropped = if (bitmapWidth == targetWidth) bitmap else Bitmap.createBitmap(bitmap, 0, 0, targetWidth, targetHeight)
            val output = ByteArrayOutputStream(256 * 1024)
            cropped.compress(Bitmap.CompressFormat.JPEG, jpegQuality, output)
            transport?.sendBinary(output.toByteArray())
            if (cropped !== bitmap) {
                cropped.recycle()
            }
            bitmap.recycle()
        } catch (e: Exception) {
            Log.e(tag, "encode frame failed", e)
        }
    }

    private fun handleControlMessage(message: String) {
        val parts = message.trim().split(' ')
        if (parts.isEmpty()) return
        when (parts[0]) {
            "TAP" -> if (parts.size >= 3) {
                RemoteInputAccessibilityService.tap(parts[1].toFloatOrNull() ?: return, parts[2].toFloatOrNull() ?: return)
            }
            "SWIPE" -> if (parts.size >= 6) {
                RemoteInputAccessibilityService.swipe(
                    parts[1].toFloatOrNull() ?: return,
                    parts[2].toFloatOrNull() ?: return,
                    parts[3].toFloatOrNull() ?: return,
                    parts[4].toFloatOrNull() ?: return,
                    parts[5].toLongOrNull() ?: 250L
                )
            }
            "KEY" -> if (parts.size >= 2) {
                when (parts[1].uppercase()) {
                    "BACK", "4" -> RemoteInputAccessibilityService.back()
                    "HOME", "3" -> RemoteInputAccessibilityService.home()
                    "RECENTS", "APP_SWITCH", "187" -> RemoteInputAccessibilityService.recents()
                }
            }
            "NOTIFICATIONS" -> RemoteInputAccessibilityService.notifications()
        }
    }

    private fun calculateTargetSize(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        val longSide = 1280
        val sourceLong = max(sourceWidth, sourceHeight).coerceAtLeast(1)
        val scale = min(1.0, longSide.toDouble() / sourceLong.toDouble())
        val width = (sourceWidth * scale).toInt().coerceAtLeast(320)
        val height = (sourceHeight * scale).toInt().coerceAtLeast(320)
        return width to height
    }

    private fun currentMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    private fun stopRemote() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        val projection = mediaProjection
        mediaProjection = null
        projection?.stop()
        transport?.close()
        transport = null
        captureThread?.quitSafely()
        captureThread = null
        encoding.set(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createNotification(text: String) = NotificationCompat.Builder(this, channelId)
        .setContentTitle("Enscen Remote App")
        .setContentText(text)
        .setSmallIcon(android.R.drawable.ic_menu_camera)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(
            this,
            30,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ))
        .addAction(
            android.R.drawable.ic_media_pause,
            "Stop",
            PendingIntent.getService(
                this,
                31,
                Intent(this, RemoteHostService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Enscen Remote Host", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopRemote()
        super.onDestroy()
    }
}

private fun ByteBuffer.rewinded(): ByteBuffer {
    rewind()
    return this
}
