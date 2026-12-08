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
        /** False for connection alerts: ring, but do not open the lock-screen alarm screen. */
        const val EXTRA_SHOW_FULLSCREEN = "show_fullscreen"
        /** Bengali title/text for a connection alert notification. */
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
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
                stopOnUnplug = intent.getBooleanExtra(EXTRA_SHOW_FULLSCREEN, true)
                val tone = intent.getStringExtra(EXTRA_TONE_URI)?.let { Uri.parse(it) }
                    ?: AlarmManagerHelper.alarmToneUri(this, null)
                val percent = intent.getIntExtra(EXTRA_PERCENT, 100)
                val notification = if (intent.getBooleanExtra(EXTRA_SHOW_FULLSCREEN, true)) {
                    NotificationHelper.alarmNotification(this, percent)
                } else {
                    NotificationHelper.connectionAlertNotification(
                        this,
                        intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                        intent.getStringExtra(EXTRA_TEXT).orEmpty()
                    )
                }
                startForeground(
                    NotificationHelper.NOTIFICATION_ID_ALARM,
                    notification
                )
                AlarmManagerHelper.startAlarm(this, tone)
            }
            ACTION_STOP -> {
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
