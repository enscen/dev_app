package com.utcbase64.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import androidx.core.app.NotificationCompat
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class TimeService : Service() {

    companion object {
        const val ACTION_START = "com.utcbase64.app.action.START_TIMER"
        const val ACTION_STOP = "com.utcbase64.app.action.STOP_TIMER"
        const val ACTION_HIDE = "com.utcbase64.app.action.HIDE_TIMER"
    }

    private val channelId = "utc_timer_channel"
    private val notificationId = 1
    private val intervalMillis = 60_000L
    private val utcTimeFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'.000Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            processTime()
            timerHandler.postDelayed(this, intervalMillis)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTimerAndKeepNotification()
                return START_STICKY
            }
            ACTION_HIDE -> {
                hideNotificationAndStopService()
                return START_NOT_STICKY
            }
        }

        startForeground(notificationId, createNotification("Dang chay, tu dong copy moi 1 phut", true))
        startTimer()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "UTC Timer Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Dich vu tao UTC Base64 moi phut"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(text: String, isRunning: Boolean) =
        NotificationCompat.Builder(this, channelId)
            .setContentTitle("Androi UTC Time Basecode64 (AUTB)")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(createActivityPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                if (isRunning) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isRunning) "Stop" else "Start",
                createServicePendingIntent(if (isRunning) ACTION_STOP else ACTION_START, 10, true)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Hide",
                createServicePendingIntent(ACTION_HIDE, 11, false)
            )
            .build()

    private fun createActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(this, 20, intent, flags)
    }

    private fun createServicePendingIntent(
        action: String,
        requestCode: Int,
        foreground: Boolean
    ): PendingIntent {
        val intent = Intent(this, TimeService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && foreground) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    private fun startTimer() {
        timerHandler.removeCallbacks(timerRunnable)
        timerRunnable.run()
    }

    private fun processTime() {
        val utcTime = utcTimeFormat.format(Date())
        val base64Time = Base64.encodeToString(
            utcTime.toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("UTC Base64", base64Time))

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(notificationId, createNotification("Da copy UTC Base64 moi nhat", true))
    }

    private fun stopTimerAndKeepNotification() {
        timerHandler.removeCallbacks(timerRunnable)
        startForeground(notificationId, createNotification("Da dung. Bam Start de chay lai", false))
    }

    private fun hideNotificationAndStopService() {
        timerHandler.removeCallbacks(timerRunnable)

        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        manager.cancel(notificationId)
        stopSelf()
    }

    override fun onDestroy() {
        timerHandler.removeCallbacks(timerRunnable)
        super.onDestroy()
    }
}
