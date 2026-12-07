package com.utcbase64.buddhistcalendar

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object CalendarNotification {
    private const val CHANNEL_ID = "buddhist_calendar_bar"
    private const val NOTIFICATION_ID = 2605

    fun show(context: Context) {
        Thread {
            show(context, CalendarData.snapshot(context.applicationContext))
        }.start()
    }

    fun show(context: Context, snapshot: CalendarData.Snapshot) {
        val appContext = context.applicationContext
        if (!canPostNotifications(appContext)) return

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(manager)

        val dateLine = snapshot.dateLine.replace('\n', ' ')

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appContext)
        }

        val notification = builder
            .setSmallIcon(R.drawable.ic_stat_ebc)
            .setContentTitle(dateLine)
            .setContentText(snapshot.eventLine)
            .setStyle(
                Notification.InboxStyle()
                    .setBigContentTitle(dateLine)
                    .addLine(snapshot.eventLine)
                    .addLine(snapshot.quote)
            )
            .setSubText("Enscen")
            .setContentIntent(activityIntent(appContext))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setPriority(Notification.PRIORITY_LOW)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Enscen Buddhist Calendar",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hiển thị lịch âm dương, ngày lễ/vía và quote trên thanh thông báo."
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun activityIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            2605,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
