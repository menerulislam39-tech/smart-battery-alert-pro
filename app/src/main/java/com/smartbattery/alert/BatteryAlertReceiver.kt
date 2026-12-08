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
 *
 * Battery-drain fix (Part C, issue 8): before this fix the receiver did
 * a Firebase network GET on EVERY event — including the 5-minute 100%
 * repeat reminder, i.e. a radio wake-up every 5 minutes all night while
 * the charger stayed in — and it did so even in BACKGROUND OFF mode and
 * even when the app was already known to be disabled. Now the local
 * gates (fully-stopped flag, cached remote kill switch, mode) are
 * checked FIRST from DataStore with no network at all, and the Firebase
 * refresh happens only on the rare charger/boot events, never on the
 * 5-minute reminder (the 15-minute backup worker and the foreground
 * live stream refresh that cache instead).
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
                val settings = repository.settings.first()
                // Local kill switch (Part C, issue 10): fully stopped =
                // this receiver does nothing at all on any battery
                // event. The reminder chain is cancelled too, so no
                // 5-minute wake-up survives the toggle.
                if (settings.appFullyStopped) {
                    AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                    return@launch
                }
                // Remote kill switch, cached: already known to be off =
                // no network refresh needed, no action at all — and a
                // ringing alarm stops right away, not just future fires.
                if (repository.remoteDisabled.first()) {
                    AlarmManagerHelper.stopAlarm()
                    AlarmManagerHelper.stopAlarmService(context.applicationContext)
                    AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                    return@launch
                }
                // Refresh the remote kill switch from Firebase — but
                // NOT on the 5-minute reminder event (a GET every
                // 5 minutes all night). Charger plug/unplug and boot
                // are rare, so the refresh stays there.
                if (intent.action != ACTION_FULL_REMINDER) {
                    val status = FirebaseControl.fetchStatus()
                    if (status != null) {
                        repository.setRemoteStatus(!status.enabled, status.message)
                        if (!status.enabled) {
                            AlarmManagerHelper.stopAlarm()
                            AlarmManagerHelper.stopAlarmService(context.applicationContext)
                            AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                            return@launch
                        }
                    }
                    // If the fetch fails, the cached value decides
                    // (fail-open unless the admin already turned it off
                    // once — handled by the cached check above).
                }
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
                        // A reboot is not an unplug: only re-arm when the
                        // phone is actually not charging any more, so a
                        // threshold that fired before the reboot does not
                        // ring again in the same charging cycle.
                        val bootInfo = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (bootInfo == null || !bootInfo.isCharging) {
                            repository.clearFired()
                        }
                        BatteryAlertEngine.scheduleBackupWork(context.applicationContext, settings)
                        // Still full and plugged in after a reboot: the
                        // reminder chain was lost with the reboot, restart it.
                        // Only in Smart Event Mode — BACKGROUND OFF promises
                        // no automatic checks.
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null && info.isCharging && info.levelPercent >= 100 &&
                            settings.mode == OperatingMode.SMART_EVENT &&
                            settings.repeatFullReminder
                        ) {
                            AlarmManagerHelper.scheduleFullReminder(context.applicationContext)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null) {
                            // Charger plugged in: ring/show the
                            // connected alert FIRST, so a threshold
                            // alarm from the engine below (e.g. plugged
                            // in exactly at 100%) wins the sound.
                            ConnectionAlertEngine.fireChargerConnected(
                                context.applicationContext,
                                settings,
                                info.levelPercent
                            )
                            BatteryAlertEngine.onBatteryChanged(context.applicationContext, settings, info)
                            ChargeSessionTracker.onReading(context.applicationContext, info)
                        }
                    }
                    ACTION_FULL_REMINDER -> {
                        // 100% repeat: only in Smart Event Mode, while
                        // still plugged in at 100% with the reminder
                        // (and the 100% threshold) on. Anything else
                        // stops the chain — no re-schedule.
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        val t100 = settings.thresholdFor(100)
                        if (info != null && info.isCharging && info.levelPercent >= 100 &&
                            settings.mode == OperatingMode.SMART_EVENT &&
                            settings.repeatFullReminder && t100?.enabled == true
                        ) {
                            var anyChannel = false
                            if (t100.notification && NotificationHelper.hasPermission(context.applicationContext)) {
                                NotificationHelper.showBatteryNotification(
                                    context.applicationContext,
                                    "এখনো চার্জে আছে",
                                    "ব্যাটারি ১০০% — চার্জার খুলে ফেলো"
                                )
                                anyChannel = true
                            }
                            if (t100.vibration && settings.vibration) {
                                AlarmManagerHelper.vibrateOnce(context.applicationContext)
                                anyChannel = true
                            }
                            if (t100.alarm && settings.alarmSound) {
                                AlarmManagerHelper.startAlarmService(
                                    context.applicationContext, settings.alarmToneUri, 100,
                                    "ব্যাটারি ১০০% — চার্জার খুলে ফেলো"
                                )
                                anyChannel = true
                            }
                            if (settings.voiceAnnounce) {
                                VoiceAnnouncer.speak(
                                    context.applicationContext,
                                    "ব্যাটারি ১০০ শতাংশ হয়েছে — চার্জ থেকে খুলো"
                                )
                                anyChannel = true
                            }
                            // No channel on at all (everything switched
                            // off, or no notification permission): stop
                            // the chain instead of waking the phone
                            // every 5 minutes all night for nothing.
                            if (anyChannel) {
                                AlarmManagerHelper.scheduleFullReminder(context.applicationContext)
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
