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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

    fun scheduleBackupWork(context: Context, settings: AppSettings) {
        val workManager = WorkManager.getInstance(context)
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

    suspend fun onBatteryChanged(context: Context, settings: AppSettings, info: BatteryInfo) {
        if (settings.mode != OperatingMode.SMART_EVENT) return
        if (info.levelPercent < 0) return
        val repository = SettingsRepository(context.applicationContext)
        val fired = repository.firedThresholds.first().toMutableSet()

        // A level drop below a fired threshold re-arms it.
        val reArmed = fired.filter { info.levelPercent < it }.toSet()
        if (reArmed.isNotEmpty()) {
            fired.removeAll(reArmed)
            // Persist the re-arm by clearing and re-marking the rest.
            repository.clearFired()
            fired.forEach { repository.markFired(it) }
        }
        if (!info.isCharging) {
            // Low thresholds (below 50%) fire while discharging; high ones need charging.
            fireDue(context, settings, info, fired, repository, chargingOnly = false)
            return
        }
        fireDue(context, settings, info, fired, repository, chargingOnly = true)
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
                info.levelPercent >= threshold.percent
            } else {
                // Discharging: only low thresholds (<= 30%) are due.
                threshold.percent <= 30 && info.levelPercent <= threshold.percent
            }
            if (!due) continue
            repository.markFired(threshold.percent)
            fired += threshold.percent
            val title = if (threshold.percent >= 100) {
                "Battery full — 100%"
            } else {
                "Battery ${threshold.percent}%"
            }
            val text = if (info.isCharging) "Charging · ${info.levelPercent}%" else "Discharging · ${info.levelPercent}%"
            if (threshold.notification && NotificationHelper.hasPermission(context)) {
                NotificationHelper.showBatteryNotification(context, title, text)
            }
            if (threshold.vibration && settings.vibration) {
                AlarmManagerHelper.vibrateOnce(context)
            }
            if (threshold.alarm && settings.alarmSound) {
                AlarmManagerHelper.startAlarmService(context, settings.alarmToneUri, threshold.percent)
            }
        }
    }

    /** Convenience entry point for the ViewModel/worker when settings are not yet loaded. */
    fun handleReading(context: Context, info: BatteryInfo) {
        CoroutineScope(Dispatchers.Default).launch {
            val repository = SettingsRepository(context.applicationContext)
            val settings = repository.settings.first()
            onBatteryChanged(context.applicationContext, settings, info)
        }
    }
}
