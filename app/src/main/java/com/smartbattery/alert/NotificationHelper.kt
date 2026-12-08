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
    /** Always-on monitor service (code 10): low importance, no sound. */
    const val CHANNEL_MONITOR = "monitor"
    const val NOTIFICATION_ID_BATTERY = 1001
    const val NOTIFICATION_ID_ALARM = 1002
    const val NOTIFICATION_ID_MONITOR = 1003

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
        // Monitor channel (code 10): the always-on service's ongoing
        // notification. LOW importance — no sound, no vibration, no
        // heads-up — it only sits in the shade to show the service is
        // alive. Do NOT hide this channel: a foreground service
        // without a visible notification can be stopped by the system.
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR,
                context.getString(R.string.notification_channel_monitor),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Always-on battery and WiFi monitoring" }
        )
    }

    fun hasPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } else {
            true
        }

    /**
     * Ongoing notification for the always-on monitor service (code 10).
     * Static text on purpose — updating it on every battery reading
     * would churn the shade for nothing. Tap opens the dashboard.
     * LOW priority + ongoing: it sits quietly in the shade and cannot
     * be swiped away while the service runs.
     */
    fun monitorNotification(context: Context): android.app.Notification {
        createChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle("Smart Battery Alert Pro চালু আছে")
            .setContentText("ব্যাটারি + WiFi নজরদারি চলছে")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent(context))
            .setOngoing(true)
            .build()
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
     * The message reaches the floating window too (code 9): when the
     * full-screen path can fire it opens AlarmActivity at once;
     * otherwise this arrives as a high-priority heads-up notification
     * and TAPPING it opens AlarmActivity with the same title/message
     * (before code 9 the tap opened the dashboard, so the message
     * never appeared in any window). "বন্ধ করো" stops the ringing;
     * "৫ মিনিট পরে" snoozes it for 5 minutes.
     */
    fun connectionAlertNotification(
        context: Context,
        title: String,
        text: String,
        showFullScreen: Boolean = false,
        percent: Int = -1
    ): android.app.Notification {
        createChannels(context)
        val stopIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val windowPending = alarmActivityPending(
            context, percent, text, title, isConnection = true, requestCode = 5
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(windowPending)
            .addAction(android.R.drawable.ic_media_pause, "বন্ধ করো", stopPending)
            .addAction(
                android.R.drawable.ic_lock_idle_alarm, "৫ মিনিট পরে",
                snoozePending(context, percent, text, title, isConnection = true, requestCode = 6)
            )
            .setOngoing(true)
        if (showFullScreen) {
            builder.setFullScreenIntent(windowPending, true)
        }
        return builder.build()
    }

    /** PendingIntent that opens the floating alarm window
     * (AlarmActivity) with this alarm's title/message/%. */
    private fun alarmActivityPending(
        context: Context,
        percent: Int,
        message: String,
        title: String,
        isConnection: Boolean,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(AlarmActivity.EXTRA_PERCENT, percent)
            putExtra(AlarmActivity.EXTRA_MESSAGE, message)
            putExtra(AlarmActivity.EXTRA_TITLE, title)
            putExtra(AlarmActivity.EXTRA_IS_CONNECTION, isConnection)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** PendingIntent for the "৫ মিনিট পরে" snooze action: a broadcast
     * to the manifest receiver (no foreground-service start needed,
     * so it works from a notification tap in the background). */
    private fun snoozePending(
        context: Context,
        percent: Int,
        message: String,
        title: String,
        isConnection: Boolean,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_SNOOZE_REQUEST)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_PERCENT, percent)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_MESSAGE, message)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_TITLE, title)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_IS_CONNECTION, isConnection)
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
        showFullScreen: Boolean,
        /** Window/notification title — "চার্জ থেকে খুলো" for battery
         * thresholds; connection alerts pass their own title. */
        title: String = "চার্জ থেকে খুলো"
    ): android.app.Notification {
        createChannels(context)
        val stopIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val fullScreenPending = alarmActivityPending(
            context, percent, message, title, isConnection = false, requestCode = 2
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fullScreenPending)
            .addAction(android.R.drawable.ic_media_pause, "বন্ধ করো", stopPending)
            .addAction(
                android.R.drawable.ic_lock_idle_alarm, "৫ মিনিট পরে",
                snoozePending(context, percent, message, title, isConnection = false, requestCode = 3)
            )
            .setOngoing(true)
        if (showFullScreen) {
            builder.setFullScreenIntent(fullScreenPending, true)
        }
        return builder.build()
    }
}
