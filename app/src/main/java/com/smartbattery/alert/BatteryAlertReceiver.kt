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
 * Background design (code 12, Telegram-style — no always-on service):
 * on plug-in this receiver starts a 15-minute AlarmManager check chain
 * ([ACTION_BATTERY_CHECK]) that reads the battery, feeds the engine,
 * records the ETA sample and checks WiFi, then re-schedules itself;
 * on unplug the chain is cancelled. While discharging, the 15-minute
 * WorkManager backup is the only watcher. Only Autostart + No
 * restrictions are needed for the system to deliver the receiver and
 * the alarms after a swipe-away — the app does not need to stay alive.
 *
 * Battery-drain fix (Part C, issue 8): before this fix the receiver did
 * a Firebase network GET on EVERY event — including the 5-minute 100%
 * repeat reminder, i.e. a radio wake-up every 5 minutes all night while
 * the charger stayed in — and it did so even in BACKGROUND OFF mode and
 * even when the app was already known to be disabled. Now the local
 * gates (fully-stopped flag, cached remote kill switch, mode) are
 * checked FIRST from DataStore with no network at all, and the Firebase
 * refresh happens only on the rare charger/boot events, never on the
 * 5-minute reminder or the 15-minute charging check (the 15-minute
 * backup worker and the foreground live stream refresh that cache
 * instead).
 */
class BatteryAlertReceiver : BroadcastReceiver() {

    companion object {
        /** 5-minute 100% repeat reminder (see AlarmManagerHelper.scheduleFullReminder). */
        const val ACTION_FULL_REMINDER = "com.smartbattery.alert.ACTION_FULL_REMINDER"
        /**
         * 15-minute charging check (code 12): while the charger is in,
         * check the battery every 15 minutes — the Telegram-style
         * replacement for the always-on service. Each firing re-schedules
         * the next one; unplug cancels the chain.
         */
        const val ACTION_BATTERY_CHECK = "com.smartbattery.alert.ACTION_BATTERY_CHECK"
        /** Snooze time reached: re-ring the snoozed alarm once. */
        const val ACTION_SNOOZE = "com.smartbattery.alert.ACTION_SNOOZE"
        /** User tapped "৫ মিনিট পরে আবার" (notification action):
         * schedule the snooze, then stop the ringing alarm. */
        const val ACTION_SNOOZE_REQUEST = "com.smartbattery.alert.ACTION_SNOOZE_REQUEST"
        /** Payload of a snooze (rides in the PendingIntent extras). */
        const val EXTRA_SNOOZE_PERCENT = "snooze_percent"
        const val EXTRA_SNOOZE_MESSAGE = "snooze_message"
        const val EXTRA_SNOOZE_TITLE = "snooze_title"
        const val EXTRA_SNOOZE_IS_CONNECTION = "snooze_is_connection"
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
                // 5-minute wake-up survives the toggle — and the
                // 15-minute charging check chain is cancelled too.
                if (settings.appFullyStopped) {
                    AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                    AlarmManagerHelper.cancelBatteryCheck(context.applicationContext)
                    return@launch
                }
                // Remote kill switch, cached: already known to be off =
                // no network refresh needed, no action at all — and a
                // ringing alarm stops right away, not just future fires.
                if (repository.remoteDisabled.first()) {
                    AlarmManagerHelper.stopAlarm()
                    AlarmManagerHelper.stopAlarmService(context.applicationContext)
                    AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                    AlarmManagerHelper.cancelBatteryCheck(context.applicationContext)
                    return@launch
                }
                // Refresh the remote kill switch from Firebase — but
                // NOT on the 5-minute reminder event (a GET every
                // 5 minutes all night) and NOT on the 15-minute
                // charging check either (same reason). Charger
                // plug/unplug and boot are rare, so the refresh stays
                // there.
                if (intent.action != ACTION_FULL_REMINDER &&
                    intent.action != ACTION_BATTERY_CHECK
                ) {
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
                    ACTION_SNOOZE_REQUEST -> {
                        // User tapped "৫ মিনিট পরে আবার" on the
                        // notification: stop the ringing alarm first
                        // (which cancels any older snooze), then
                        // schedule the new one — the order matters.
                        AlarmManagerHelper.stopAlarm()
                        AlarmManagerHelper.stopAlarmService(context.applicationContext)
                        context.applicationContext.sendBroadcast(
                            Intent(AlarmService.ACTION_ALARM_STOPPED)
                        )
                        AlarmManagerHelper.scheduleSnooze(
                            context.applicationContext,
                            intent.getIntExtra(EXTRA_SNOOZE_PERCENT, 100),
                            intent.getStringExtra(EXTRA_SNOOZE_MESSAGE)
                                ?: "ব্যাটারি ১০০% — চার্জার খুলে ফেলো",
                            intent.getStringExtra(EXTRA_SNOOZE_TITLE)
                                ?: "চার্জ থেকে খুলো",
                            intent.getBooleanExtra(EXTRA_SNOOZE_IS_CONNECTION, false)
                        )
                    }
                    ACTION_SNOOZE -> {
                        // Snooze time reached: re-ring the same alarm
                        // once. The fully-stopped / remote kill-switch
                        // gates above already ran, so a stopped app
                        // never re-rings from a snooze.
                        val percent = intent.getIntExtra(EXTRA_SNOOZE_PERCENT, 100)
                        val message = intent.getStringExtra(EXTRA_SNOOZE_MESSAGE)
                            ?: "ব্যাটারি ${toBengaliDigits(percent)}% — চার্জার খুলে ফেলো"
                        val title = intent.getStringExtra(EXTRA_SNOOZE_TITLE)
                            ?: "চার্জ থেকে খুলো"
                        if (intent.getBooleanExtra(EXTRA_SNOOZE_IS_CONNECTION, false)) {
                            AlarmManagerHelper.startConnectionAlarmService(
                                context.applicationContext,
                                settings.alarmToneUri, title, message, percent
                            )
                        } else {
                            AlarmManagerHelper.startAlarmService(
                                context.applicationContext,
                                settings.alarmToneUri, percent, message
                            )
                        }
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        ConnectionAlertEngine.fireChargerDisconnected(
                            context.applicationContext,
                            settings,
                            info?.levelPercent ?: -1
                        )
                        repository.clearFired()
                        AlarmManagerHelper.cancelFullReminder(context.applicationContext)
                        // Charging check chain ends with the charger:
                        // cancel the pending 15-minute check so no
                        // wake-up survives the unplug.
                        AlarmManagerHelper.cancelBatteryCheck(context.applicationContext)
                        // The charger is out, so a battery snooze's job
                        // is done — cancel it. A connection snooze was
                        // explicitly asked for, so it is left alone.
                        AlarmManagerHelper.cancelSnooze(
                            context.applicationContext, isConnection = false
                        )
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
                        if (info != null && info.isCharging &&
                            settings.mode == OperatingMode.SMART_EVENT
                        ) {
                            // Re-seed the 15-minute charging check chain
                            // too: a reboot while plugged in must not
                            // leave charging unwatched until the next
                            // plug event.
                            AlarmManagerHelper.scheduleBatteryCheck(context.applicationContext)
                        }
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
                            // First ETA sample of this session, right
                            // away (the 15-minute checks add the rest).
                            SettingsRepository(context.applicationContext).recordChargeSample(
                                System.currentTimeMillis(), info.levelPercent, true
                            )
                            // Charging check chain (code 12): while the
                            // charger is in, check the battery every
                            // 15 minutes — the Telegram-style
                            // replacement for the always-on service.
                            // Only in Smart Event Mode; BACKGROUND OFF
                            // promises no automatic checks.
                            if (settings.mode == OperatingMode.SMART_EVENT) {
                                AlarmManagerHelper.scheduleBatteryCheck(context.applicationContext)
                            }
                        }
                    }
                    ACTION_BATTERY_CHECK -> {
                        // 15-minute charging check (code 12): the
                        // Telegram-style replacement for the always-on
                        // service. While the charger is in, the chain
                        // re-schedules itself every 15 minutes; unplug
                        // cancels it (POWER_DISCONNECTED above). The
                        // fully-stopped / remote kill-switch gates
                        // above already ran, so a stopped app never
                        // checks.
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null && info.isCharging) {
                            BatteryAlertEngine.onBatteryChanged(
                                context.applicationContext, settings, info
                            )
                            ChargeSessionTracker.onReading(context.applicationContext, info)
                            SettingsRepository(context.applicationContext).recordChargeSample(
                                System.currentTimeMillis(), info.levelPercent, true
                            )
                            BatteryWidgetProvider.updateAll(context.applicationContext, info)
                            ConnectionAlertEngine.checkWifiTransition(
                                context.applicationContext, settings
                            )
                            // Chain the next check in 15 minutes.
                            // One-shot + re-schedule (not setRepeating):
                            // unplug cancels the pending one and the
                            // chain stops cleanly.
                            AlarmManagerHelper.scheduleBatteryCheck(context.applicationContext)
                        }
                        // Not charging (or unreadable): the chain ends
                        // — no re-schedule. The next plug-in, boot,
                        // app-open, or the 15-minute backup worker
                        // re-seeds it.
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
