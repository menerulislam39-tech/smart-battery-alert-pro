package com.smartbattery.alert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Short-lived foreground service that exists ONLY while the alarm rings.
 * It is started when a threshold with Alarm ON fires and stops itself
 * the moment the user presses Stop (or Snooze). No permanent service
 * runs during charging.
 *
 * While it rings it also listens for the charger being unplugged
 * (ACTION_POWER_DISCONNECTED, the same broadcast the manifest receiver
 * uses): unplugging is exactly what the alarm asks the user to do, so
 * a battery alarm stops the moment the charger comes out. Connection
 * alerts are excluded — a WiFi alert must not stop just because the
 * charger was unplugged, and the charger-disconnected alert itself
 * fires ON unplug.
 */
class AlarmService : Service() {

    companion object {
        const val ACTION_START = "com.smartbattery.alert.ACTION_START_ALARM"
        const val ACTION_STOP = "com.smartbattery.alert.ACTION_STOP_ALARM"
        const val EXTRA_TONE_URI = "tone_uri"
        /** Battery % that fired the alarm (e.g. 85 or 100), shown on the alarm screen. */
        const val EXTRA_PERCENT = "percent"
        /** Bengali message shown in the floating window + notification
         * (e.g. "ব্যাটারি ৮৫% হয়েছে — চার্জার খুলে ফেলো"). */
        const val EXTRA_MESSAGE = "message"
        /** False for connection alerts: ring, but do not open the lock-screen alarm screen. */
        const val EXTRA_SHOW_FULLSCREEN = "show_fullscreen"
        /**
         * Whether unplugging the charger stops this alarm. Battery
         * alarms: true; connection alerts: false. A separate extra on
         * purpose — borrowing EXTRA_SHOW_FULLSCREEN for this silently
         * breaks the day any caller sends a battery alarm without a
         * full-screen intent.
         */
        const val EXTRA_STOP_ON_UNPLUG = "stop_on_unplug"
        /** Sent when the notification's "বন্ধ করো" stops the service,
         * so AlarmActivity (if open) closes too instead of staying
         * on screen with the screen-on flag. */
        const val ACTION_ALARM_STOPPED = "com.smartbattery.alert.ACTION_ALARM_STOPPED"
        /** Bengali title/text for a connection alert notification. */
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        /** True when this alarm is a connection alert (charger/WiFi),
         * so the floating window's snooze re-fires it the same way. */
        const val EXTRA_IS_CONNECTION = "is_connection"
    }

    /** True only while a battery-threshold alarm is ringing (see above). */
    private var stopOnUnplug = true

    private val unplugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_DISCONNECTED && stopOnUnplug) {
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this, unplugReceiver,
            IntentFilter(Intent.ACTION_POWER_DISCONNECTED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                stopOnUnplug = intent.getBooleanExtra(
                    EXTRA_STOP_ON_UNPLUG,
                    intent.getBooleanExtra(EXTRA_SHOW_FULLSCREEN, true)
                )
                val tone = intent.getStringExtra(EXTRA_TONE_URI)?.let { Uri.parse(it) }
                    ?: AlarmManagerHelper.alarmToneUri(this, null)
                val percent = intent.getIntExtra(EXTRA_PERCENT, 100)
                val message = intent.getStringExtra(EXTRA_MESSAGE)
                    ?: "ব্যাটারি ${toBengaliDigits(percent)}% হয়েছে — চার্জার খুলে ফেলো"
                // Full-screen only when it can REALLY fire: Android 14+
                // full-screen-intent permission AND the overlay switch
                // (HyperOS also wants the MIUI pop-up switch — the
                // checklist's overlay row covers both). If either is
                // off, attaching the intent would silently show
                // nothing, so the message goes out as a high-priority
                // heads-up notification instead, and tapping it opens
                // the alarm screen with the same message.
                val showFullScreen = PermissionChecker.canUseFullScreenIntent(this) &&
                    PermissionChecker.canDrawOverlays(this)
                val notification = if (intent.getBooleanExtra(EXTRA_SHOW_FULLSCREEN, true)) {
                    NotificationHelper.alarmNotification(this, percent, message, showFullScreen)
                } else {
                    // Connection alerts reach the floating window too
                    // (code 9): same full-screen gate as battery
                    // alarms, so the message shows in AlarmActivity —
                    // before code 9 the tap opened the dashboard and
                    // the window never appeared for these alerts.
                    // The MIUI pop-up switch is a third gate the app
                    // cannot read — the Setup checklist covers it.
                    NotificationHelper.connectionAlertNotification(
                        this,
                        intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                        intent.getStringExtra(EXTRA_TEXT).orEmpty(),
                        showFullScreen,
                        intent.getIntExtra(EXTRA_PERCENT, -1)
                    )
                }
                startForeground(
                    NotificationHelper.NOTIFICATION_ID_ALARM,
                    notification
                )
                AlarmManagerHelper.startAlarm(this, tone)
            }
            ACTION_STOP -> {
                // Tell the alarm screen to close too — stopping only
                // the service left AlarmActivity open with the screen
                // kept on, forcing a second "বন্ধ করো" tap.
                sendBroadcast(Intent(ACTION_ALARM_STOPPED))
                // A stopped alarm must not ring again: cancel any
                // pending snooze (a snooze is scheduled AFTER the
                // stop in its own flow, so this never kills a fresh
                // snooze).
                AlarmManagerHelper.cancelSnooze(this, isConnection = false)
                AlarmManagerHelper.cancelSnooze(this, isConnection = true)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unplugReceiver) }
        AlarmManagerHelper.stopAlarm()
        super.onDestroy()
    }
}
