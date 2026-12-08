package com.smartbattery.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Manifest-registered receiver for charger connect/disconnect and boot.
 * It never polls: it only reacts to system events, then hands the work
 * to [BatteryAlertEngine]. ACTION_BATTERY_CHANGED is handled separately
 * by BatteryViewModel (dynamic registration — the system does not deliver
 * it to manifest receivers).
 */
class BatteryAlertReceiver : BroadcastReceiver() {

    companion object {
        /** 5-minute 100% repeat reminder (see AlarmManagerHelper.scheduleFullReminder). */
        const val ACTION_FULL_REMINDER = "com.smartbattery.alert.ACTION_FULL_REMINDER"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val repository = SettingsRepository(context.applicationContext)
                // Admin kill switch: refresh from Firebase on every system
                // event (one tiny GET, only on charger/boot events), then
                // honour the cached value. While off, do nothing at all.
                // If the fetch fails, the cached value decides (fail-open
                // unless the admin already turned it off once).
                val status = FirebaseControl.fetchStatus()
                if (status != null) {
                    repository.setRemoteStatus(!status.enabled, status.message)
                }
                if (status?.enabled == false ||
                    (status == null && repository.remoteDisabled.first())
                ) {
                    return@launch
                }
                val settings = repository.settings.first()
                when (intent.action) {
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        ConnectionAlertEngine.fireChargerDisconnected(
                            context.applicationContext,
                            settings,
                            info?.levelPercent ?: -1
                        )
                        repository.clearFired()
                        AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                        if (info != null) {
                            ChargeSessionTracker.onReading(context.applicationContext, info)
                        }
                    }
                    Intent.ACTION_BOOT_COMPLETED -> {
                        repository.clearFired()
                        BatteryAlertEngine.scheduleBackupWork(context.applicationContext, settings)
                        // Still full and plugged in after a reboot: the
                        // reminder chain was lost with the reboot, restart it.
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null && info.isCharging && info.levelPercent >= 100 &&
                            settings.repeatFullReminder
                        ) {
                            AlarmManagerHelper.scheduleFullReminder(context.applicationContext)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null) {
                            BatteryAlertEngine.onBatteryChanged(context.applicationContext, settings, info)
                            ChargeSessionTracker.onReading(context.applicationContext, info)
                        }
                    }
                    ACTION_FULL_REMINDER -> {
                        // 100% repeat: only while still plugged in at 100%
                        // with the reminder (and the 100% threshold) on.
                        // Anything else stops the chain — no re-schedule.
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        val t100 = settings.thresholdFor(100)
                        if (info != null && info.isCharging && info.levelPercent >= 100 &&
                            settings.repeatFullReminder && t100?.enabled == true
                        ) {
                            if (t100.notification && NotificationHelper.hasPermission(context.applicationContext)) {
                                NotificationHelper.showBatteryNotification(
                                    context.applicationContext,
                                    "এখনো চার্জে আছে",
                                    "ব্যাটারি ১০০% — চার্জার খুলে ফেলো"
                                )
                            }
                            if (t100.vibration && settings.vibration) {
                                AlarmManagerHelper.vibrateOnce(context.applicationContext)
                            }
                            if (t100.alarm && settings.alarmSound) {
                                AlarmManagerHelper.startAlarmService(
                                    context.applicationContext, settings.alarmToneUri, 100
                                )
                            }
                            AlarmManagerHelper.scheduleFullReminder(context.applicationContext)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
