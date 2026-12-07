package com.utcbase64.remotehost

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.net.URI

class RemoteViewerService : Service() {
    companion object {
        const val ACTION_START = "com.utcbase64.remotehost.VIEWER_START"
        const val ACTION_STOP = "com.utcbase64.remotehost.VIEWER_STOP"

        fun sendControl(command: String) {
            currentTransport?.sendControl(command)
        }

        fun sendControlBlocking(command: String) {
            currentTransport?.sendControlBlocking(command)
        }

        fun stopRemotePcHost() {
            currentTransport?.closeWithControl("BYE phone-viewer")
            currentTransport = null
        }

        @Volatile private var currentTransport: WsViewerTransport? = null
    }

    private val channelId = "remote_viewer_channel"
    private val notificationId = 89
    private var transport: WsViewerTransport? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopViewer()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> startViewer()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startViewer() {
        stopViewer()
        try {
            startForeground(notificationId, createNotification())
        } catch (_: Exception) {
            stopSelf()
            return
        }
        val relay = getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
            .getString(SettingsStore.KEY_RELAY_URL, "ws://127.0.0.1:8765/remote")
            ?.trim()
            ?.trimEnd('\\')
            .orEmpty()
        val relayUri = try {
            URI(relay)
        } catch (_: Exception) {
            stopSelf()
            return
        }
        transport = WsViewerTransport(relayUri, ::showFrame).also {
            currentTransport = it
            it.connect()
        }
    }

    private fun showFrame(bytes: ByteArray) {
        RemoteViewerFrameHub.publish(bytes)
    }

    private fun stopViewer() {
        transport?.closeWithControl("BYE phone-viewer")
        if (currentTransport == transport) {
            currentTransport = null
        }
        transport = null
        RemoteViewerFrameHub.clear()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun createNotification() = NotificationCompat.Builder(this, channelId)
        .setContentTitle("Enscen Remote Viewer")
        .setContentText("Viewing remote PC screen")
        .setSmallIcon(android.R.drawable.ic_menu_view)
        .setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(
            this,
            40,
            Intent(this, RemoteViewerActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ))
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            PendingIntent.getService(
                this,
                41,
                Intent(this, RemoteViewerService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channelId, "Enscen Remote Viewer", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onDestroy() {
        stopViewer()
        super.onDestroy()
    }
}
