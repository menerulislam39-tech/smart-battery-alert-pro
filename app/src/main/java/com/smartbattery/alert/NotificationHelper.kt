package com.smartbattery.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object NotificationHelper {
    const val CHANNEL_BATTERY = "battery_alerts"
    const val CHANNEL_ALARM = "battery_alarm"
    const val NOTIFICATION_ID_BATTERY = 1001
    const val NOTIFICATION_ID_ALARM = 1002

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // A channel created by an older install keeps its old settings:
        // re-creating it changes nothing. So delete the alarm channel once
        // if it does not have lock-screen visibility PUBLIC, then the
        // create below makes a fresh one with the right visibility.
        if (manager.getNotificationChannel(CHANNEL_ALARM)?.lockscreenVisibility != Notification.VISIBILITY_PUBLIC) {
            manager.deleteNotificationChannel(CHANNEL_ALARM)
        }
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BATTERY,
                context.getString(R.string.notification_channel_battery),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Battery level and charging alerts" }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALARM,
                context.getString(R.string.notification_channel_alarm),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Full battery alarm"
                // The alarm screen must be readable on the lock screen.
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun hasPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            true
        }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showBatteryNotification(context: Context, title: String, text: String) {
        createChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_BATTERY)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BATTERY, notification)
    }

    /**
     * Ongoing alarm notification for a connection alert (charger/WiFi).
     * Same foreground-service notification as the battery alarm, with a
     * Stop action — but deliberately NO full-screen intent: the big
     * lock-screen screen (AlarmActivity) stays for battery thresholds
     * only. This one arrives as a normal high-priority notification
     * (visible on the lock screen, PUBLIC) that the user can tap.
     */
    fun connectionAlertNotification(context: Context, title: String, text: String): android.app.Notification {
        createChannels(context)
        val stopIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent(context))
            .addAction(android.R.drawable.ic_media_pause, "বন্ধ করো", stopPending)
            .setOngoing(true)
            .build()
    }

    /**
     * Ongoing alarm notification with a Stop action. Used by AlarmService while it rings.
     *
     * The notification carries a full-screen intent for [AlarmActivity]:
     * when the alarm fires, Android opens the big "চার্জ থেকে খুলো" screen
     * even over the lock screen (needs USE_FULL_SCREEN_INTENT, declared in
     * the manifest for Android 14+). If the system/user has not granted the
     * full-screen intent, this same notification still arrives as a
     * high-priority heads-up notification, and tapping it opens the
     * alarm screen. Either way the "বন্ধ করো" action below stops the
     * ringing at once — the alarm can always be stopped from the
     * notification shade, even when the full-screen screen never appears.
     */
    fun alarmNotification(context: Context, percent: Int): android.app.Notification {
        createChannels(context)
        val stopIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val fullScreenIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(AlarmActivity.EXTRA_PERCENT, percent)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val fullScreenPending = PendingIntent.getActivity(
            context, 2, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val percentBn = toBengaliDigits(percent)
        return NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("চার্জ থেকে খুলো")
            .setContentText("ব্যাটারি $percentBn% হয়েছে — চার্জার খুলে ফেলো")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .addAction(android.R.drawable.ic_media_pause, "বন্ধ করো", stopPending)
            .setOngoing(true)
            .build()
    }
}
