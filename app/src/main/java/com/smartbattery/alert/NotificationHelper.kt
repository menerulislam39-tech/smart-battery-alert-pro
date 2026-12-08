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
        // Remember the one-time fix: a user who deliberately hid the
        // lock-screen content must not have their choice wiped on
        // every launch.
        val fixed = context.getSharedPreferences("sba_channels", Context.MODE_PRIVATE)
        if (!fixed.getBoolean("alarm_visibility_fixed", false)) {
            if (manager.getNotificationChannel(CHANNEL_ALARM)?.lockscreenVisibility != Notification.VISIBILITY_PUBLIC) {
                manager.deleteNotificationChannel(CHANNEL_ALARM)
            }
            fixed.edit().putBoolean("alarm_visibility_fixed", true).apply()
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
     * [message] is the Bengali line shown in the notification AND in
     * the floating alarm window (AlarmActivity gets the same text
     * through the full-screen / content intent).
     *
     * [showFullScreen]: true only when the full-screen path can really
     * fire (AlarmService checks the Android 14+ full-screen-intent
     * permission AND the overlay switch). When false the full-screen
     * intent is NOT attached — on HyperOS an attached-but-blocked
     * intent shows nothing at all — and this same notification
     * arrives as a high-priority heads-up notification carrying the
     * message, with a tap opening the alarm screen. Either way the
     * "বন্ধ করো" action below stops the ringing at once.
     */
    fun alarmNotification(
        context: Context,
        percent: Int,
        message: String,
        showFullScreen: Boolean
    ): android.app.Notification {
        createChannels(context)
        val stopIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val fullScreenIntent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(AlarmActivity.EXTRA_PERCENT, percent)
            putExtra(AlarmActivity.EXTRA_MESSAGE, message)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val fullScreenPending = PendingIntent.getActivity(
            context, 2, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("চার্জ থেকে খুলো")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fullScreenPending)
            .addAction(android.R.drawable.ic_media_pause, "বন্ধ করো", stopPending)
            .setOngoing(true)
        if (showFullScreen) {
            builder.setFullScreenIntent(fullScreenPending, true)
        }
        return builder.build()
    }
}
