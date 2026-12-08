package com.smartbattery.alert

import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.IBinder

/**
 * Short-lived foreground service that exists ONLY while the alarm rings.
 * It is started when a threshold with Alarm ON fires and stops itself
 * the moment the user presses Stop (or Snooze). No permanent service
 * runs during charging.
 */
class AlarmService : Service() {

    companion object {
        const val ACTION_START = "com.smartbattery.alert.ACTION_START_ALARM"
        const val ACTION_STOP = "com.smartbattery.alert.ACTION_STOP_ALARM"
        const val EXTRA_TONE_URI = "tone_uri"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val tone = intent.getStringExtra(EXTRA_TONE_URI)?.let { Uri.parse(it) }
                    ?: AlarmManagerHelper.alarmToneUri(this, null)
                startForeground(
                    NotificationHelper.NOTIFICATION_ID_ALARM,
                    NotificationHelper.alarmNotification(this)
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
        AlarmManagerHelper.stopAlarm()
        super.onDestroy()
    }
}
