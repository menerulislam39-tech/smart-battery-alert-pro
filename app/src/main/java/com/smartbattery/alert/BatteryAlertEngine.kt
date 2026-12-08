package com.smartbattery.alert

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.smartbattery.alert.workers.BatteryBackupWorker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Decides, for one battery reading, whether any configured threshold
 * fires — and fires it at most once per charging cycle.
 *
 * Rules:
 * - Only in SMART_EVENT mode (BACKGROUND OFF never fires automatically).
 * - A threshold fires when the level reaches it while charging (100%
 *   fires at full charge; low thresholds fire while discharging).
 * - A fired threshold is recorded and never fires again until the
 *   charger is unplugged or the level drops below it.
 */
object BatteryAlertEngine {

    const val BACKUP_WORK_NAME = "battery-backup-check"

    /**
     * Serialises every reading: ACTION_BATTERY_CHANGED arrives often,
     * and the same reading can enter from the ViewModel receiver, the
     * manifest receiver, and the backup worker at once. Without this,
     * two coroutines could both see a threshold as not-fired and both
     * ring it, and the fired-set read-modify-write could lose updates.
     */
    private val engineMutex = Mutex()

    /** One shared scope for handleReading — no unbounded scope per reading. */
    private val engineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** Last charging state seen in this process; null = not synced yet. */
    @Volatile
    private var lastCharging: Boolean? = null

    fun scheduleBackupWork(context: Context, settings: AppSettings) {
        val workManager = WorkManager.getInstance(context)
        // Local kill switch (Part C, issue 10): fully stopped = no
        // background work at all, whatever the mode says.
        if (settings.appFullyStopped) {
            workManager.cancelUniqueWork(BACKUP_WORK_NAME)
            return
        }
        if (settings.mode != OperatingMode.SMART_EVENT || !settings.backupChecking) {
            workManager.cancelUniqueWork(BACKUP_WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<BatteryBackupWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().build())
            .build()
        workManager.enqueueUniquePeriodicWork(
            BACKUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelBackupWork(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(BACKUP_WORK_NAME)
    }

    suspend fun onBatteryChanged(
        context: Context,
        settings: AppSettings,
        info: BatteryInfo,
        /**
         * Manual check ("এখনই চেক করো"): bypasses the SMART_EVENT
         * mode gate only. The fully-stopped flag and the remote kill
         * switch still apply, and no automatic 5-minute reminder
         * chain is ever started from a manual check in BACKGROUND
         * OFF mode (see the mode guards below).
         */
        manual: Boolean = false
    ) {
        engineMutex.withLock {
            onBatteryChangedLocked(context, settings, info, manual)
        }
    }

    private suspend fun onBatteryChangedLocked(
        context: Context,
        settings: AppSettings,
        info: BatteryInfo,
        manual: Boolean
    ) {
        // Local kill switch (Part C, issue 10): fully stopped = no
        // threshold, overheat, or reminder fires from any path —
        // not even a manual check.
        if (settings.appFullyStopped) return
        if (settings.mode != OperatingMode.SMART_EVENT && !manual) return
        if (info.levelPercent < 0) return
        val repository = SettingsRepository(context.applicationContext)
        // Admin kill switch (Firebase, cached): while the app is off,
        // no threshold, overheat, or reminder fires from any path.
        // A ringing alarm must stop here too — merely returning would
        // leave it ringing until the next reading that happens to
        // take another path.
        if (repository.remoteDisabled.first()) {
            AlarmManagerHelper.stopAlarm()
            AlarmManagerHelper.stopAlarmService(context.applicationContext)
            AlarmManagerHelper.cancelFullReminder(context.applicationContext)
            return
        }
        val fired = repository.firedThresholds.first().toMutableSet()

        // Charger unplugged: the next plug-in starts a new charging
        // cycle, so every threshold re-arms. Without this, a threshold
        // that fired once stays silent on the next charge unless the
        // level first drops below it — e.g. 85% fires, the charger is
        // unplugged at 90% and plugged back in at 88%, and 85% never
        // rings again. (The manifest receiver also clears on
        // POWER_DISCONNECTED; this covers the live/worker path when
        // that broadcast is missed or delayed.)
        if (lastCharging == null) {
            // First reading in this process: sync with the stored
            // open session, if one was left open by a killed process.
            lastCharging = repository.hasOpenChargeSession()
        }
        val wasCharging = lastCharging ?: false
        if (wasCharging && !info.isCharging) {
            repository.clearFired()
            fired.clear()
        }
        lastCharging = info.isCharging

        // A level drop below a fired threshold re-arms it.
        val reArmed = fired.filter { info.levelPercent < it }.toSet()
        if (reArmed.isNotEmpty()) {
            fired.removeAll(reArmed)
            // Persist the re-arm by clearing and re-marking the rest.
            repository.clearFired()
            fired.forEach { repository.markFired(it) }
        }
        if (!info.isCharging) {
            // Low thresholds (30% or below) fire while discharging;
            // high ones need charging.
            fireDue(context, settings, info, fired, repository, chargingOnly = false)
        } else {
            fireDue(context, settings, info, fired, repository, chargingOnly = true)
        }
        checkOverheat(context, settings, info, repository)
        // Process-death recovery for the 100% reminder: if the process
        // died while plugged in at 100%, the fired flag survived but
        // the 5-minute chain died with it. Re-schedule it — but only
        // when none is already pending, so the 5-minute cadence is
        // never reset by the frequent battery readings. Only in
        // Smart Event Mode: a manual check in BACKGROUND OFF must
        // never start an automatic chain behind the user's back.
        if (info.isCharging && info.levelPercent >= 100 && settings.repeatFullReminder &&
            settings.mode == OperatingMode.SMART_EVENT
        ) {
            val t100 = settings.thresholdFor(100)
            if (t100?.enabled == true && !AlarmManagerHelper.isFullReminderScheduled(context)) {
                AlarmManagerHelper.scheduleFullReminder(context)
            }
        }
    }

    /**
     * Overheat alert: fires once when the battery reaches 40°C and
     * re-arms only after it cools below 38°C, so one hot episode does
     * not ring again and again. Works while charging and discharging.
     */
    private suspend fun checkOverheat(
        context: Context,
        settings: AppSettings,
        info: BatteryInfo,
        repository: SettingsRepository
    ) {
        val overheat = settings.overheat
        if (!overheat.enabled) return
        if (info.temperatureCelsius.isNaN()) return
        val fired = repository.overheatFired.first()
        if (info.temperatureCelsius >= 40f && !fired) {
            val tempText = "%.1f".format(info.temperatureCelsius)
            val title = "ব্যাটারি গরম হয়ে গেছে"
            val text = "তাপমাত্রা $tempText°C — চার্জার খুলে ঠান্ডা হতে দাও"
            var delivered = false
            if (overheat.notification && NotificationHelper.hasPermission(context)) {
                NotificationHelper.showBatteryNotification(context, title, text)
                delivered = true
            }
            if (overheat.vibration && settings.vibration) {
                AlarmManagerHelper.vibrateOnce(context)
                delivered = true
            }
            if (overheat.alarm && settings.alarmSound) {
                AlarmManagerHelper.startConnectionAlarmService(
                    context, settings.alarmToneUri, title, text, info.levelPercent
                )
                delivered = true
            }
            if (settings.voiceAnnounce) {
                VoiceAnnouncer.speak(context, "ব্যাটারি গরম হয়ে গেছে — চার্জার খুলে ফেলো")
                delivered = true
            }
            // Mark fired only when at least one channel actually tried
            // to alert — otherwise a silent failure would burn this
            // hot episode forever with no alert at all.
            if (delivered) repository.setOverheatFired(true)
        } else if (info.temperatureCelsius < 38f && fired) {
            // Cooled down: re-arm for the next hot episode.
            repository.setOverheatFired(false)
        }
    }

    private suspend fun fireDue(
        context: Context,
        settings: AppSettings,
        info: BatteryInfo,
        fired: MutableSet<Int>,
        repository: SettingsRepository,
        chargingOnly: Boolean
    ) {
        for (threshold in settings.thresholds) {
            if (!threshold.enabled) continue
            if (threshold.percent in fired) continue
            val due = if (chargingOnly) {
                // Any threshold at or below the level is due while
                // charging — a low threshold (e.g. 10%) also fires as
                // catch-up right after plugging in.
                info.levelPercent >= threshold.percent
            } else {
                // Discharging: only low thresholds (<= 30%) are due.
                threshold.percent <= 30 && info.levelPercent <= threshold.percent
            }
            if (!due) continue
            val title = if (threshold.percent >= 100) {
                "ব্যাটারি ১০০% হয়েছে — চার্জার খুলে ফেলো"
            } else {
                "ব্যাটারি ${toBengaliDigits(threshold.percent)}% হয়েছে"
            }
            val text = if (info.isCharging) {
                "চার্জ হচ্ছে · ${toBengaliDigits(info.levelPercent)}%"
            } else {
                "চার্জ কমছে · ${toBengaliDigits(info.levelPercent)}%"
            }
            var delivered = false
            if (threshold.notification && NotificationHelper.hasPermission(context)) {
                NotificationHelper.showBatteryNotification(context, title, text)
                delivered = true
            }
            if (threshold.vibration && settings.vibration) {
                AlarmManagerHelper.vibrateOnce(context)
                delivered = true
            }
            if (threshold.alarm && settings.alarmSound) {
                if (info.isCharging && threshold.percent >= 50) {
                    // High threshold while charging: the big lock-screen
                    // "চার্জ থেকে খুলো" alarm is the right message.
                    AlarmManagerHelper.startAlarmService(
                        context, settings.alarmToneUri, threshold.percent,
                        "ব্যাটারি ${toBengaliDigits(threshold.percent)}% হয়েছে — চার্জার খুলে ফেলো"
                    )
                } else {
                    // Low threshold: the "চার্জ থেকে খুলো" screen would
                    // be the wrong message (the battery is low, or it
                    // only just reached a low level while charging).
                    // A plain notification + ringing, no full-screen.
                    val (alarmTitle, alarmText) = if (info.isCharging) {
                        "ব্যাটারি ${toBengaliDigits(threshold.percent)}% হয়েছে" to
                            "চার্জ হচ্ছে · ${info.levelPercent}%"
                    } else {
                        "ব্যাটারি কমে গেছে" to
                            "ব্যাটারি ${toBengaliDigits(info.levelPercent)}% — চার্জার লাগাও"
                    }
                    AlarmManagerHelper.startConnectionAlarmService(
                        context, settings.alarmToneUri, alarmTitle, alarmText,
                        info.levelPercent
                    )
                }
                delivered = true
            }
            if (settings.voiceAnnounce) {
                val message = when {
                    threshold.percent >= 100 ->
                        "ব্যাটারি ${toBengaliDigits(threshold.percent)} শতাংশ হয়েছে — চার্জ থেকে খুলো"
                    info.isCharging ->
                        "ব্যাটারি ${toBengaliDigits(threshold.percent)} শতাংশ হয়েছে"
                    else ->
                        "ব্যাটারি ${toBengaliDigits(threshold.percent)} শতাংশ — চার্জার লাগাও"
                }
                VoiceAnnouncer.speak(context, message)
                delivered = true
            }
            // Mark fired only after at least one channel actually
            // tried — marking first meant a failed alert (no
            // permission, dead service) could never ring again until
            // the charger was unplugged.
            if (delivered) {
                repository.markFired(threshold.percent)
                fired += threshold.percent
            }
            if (delivered && threshold.percent >= 100 && info.isCharging && settings.repeatFullReminder &&
                settings.mode == OperatingMode.SMART_EVENT
            ) {
                // First reminder in 5 minutes; each firing re-schedules
                // itself until the charger is unplugged. Never from a
                // manual check in BACKGROUND OFF mode.
                AlarmManagerHelper.scheduleFullReminder(context)
            }
        }
    }

    /** Convenience entry point for the ViewModel/worker when settings are not yet loaded. */
    fun handleReading(context: Context, info: BatteryInfo, manual: Boolean = false) {
        engineScope.launch {
            val repository = SettingsRepository(context.applicationContext)
            val settings = repository.settings.first()
            onBatteryChanged(context.applicationContext, settings, info, manual)
        }
    }
}
