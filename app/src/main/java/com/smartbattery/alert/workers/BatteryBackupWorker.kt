package com.smartbattery.alert.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartbattery.alert.AlarmManagerHelper
import com.smartbattery.alert.BatteryAlertEngine
import com.smartbattery.alert.BatteryManagerHelper
import com.smartbattery.alert.ConnectionAlertEngine
import com.smartbattery.alert.FirebaseControl
import com.smartbattery.alert.OperatingMode
import com.smartbattery.alert.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Optional backup check, at most once every 15 minutes (the WorkManager
 * minimum). It only re-reads the battery once per run — no polling,
 * no foreground service. If the app was killed, this is what can still
 * catch a missed 100% alert. Disabled automatically in BACKGROUND OFF
 * mode and when the user turns backup checking off.
 *
 * Battery-drain fix (Part C, issue 8): the local gates are checked
 * FIRST, from DataStore only — no network at all when the app is
 * fully stopped, in BACKGROUND OFF mode, with backup checking off,
 * or already remotely disabled. Before this fix the worker did two
 * Firebase GETs on every run even when it was about to do nothing.
 *
 * Every run also refreshes the Firebase status + update into the
 * DataStore cache (two tiny GETs): even with the app closed, a new
 * value arrives within 15 minutes at most, and a switched-off kill
 * switch stops a ringing alarm. Fail-open — when offline or broken,
 * the cached values stay.
 */
class BatteryBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = SettingsRepository(applicationContext)
        // Local gates first — no network, no battery read, no work.
        val settings = repository.settings.first()
        if (settings.appFullyStopped) return Result.success()
        if (settings.mode != OperatingMode.SMART_EVENT || !settings.backupChecking) {
            return Result.success()
        }
        if (repository.remoteDisabled.first()) return Result.success()
        // Admin kill switch + update, refreshed from Firebase first:
        // with the app closed this is how a new value arrives (within
        // 15 minutes), and how a switched-off kill switch stops a
        // ringing alarm. Offline or broken = keep the cached values.
        val status = FirebaseControl.fetchStatus()
        if (status != null) {
            repository.setRemoteStatus(!status.enabled, status.message)
            if (!status.enabled) {
                AlarmManagerHelper.stopAlarm()
                AlarmManagerHelper.stopAlarmService(applicationContext)
                AlarmManagerHelper.cancelFullReminder(applicationContext)
                return Result.success()
            }
        }
        FirebaseControl.fetchRemoteUpdate()?.let { repository.setRemoteUpdate(it) }
        val info = BatteryManagerHelper.readCurrent(applicationContext) ?: return Result.success()
        BatteryAlertEngine.onBatteryChanged(applicationContext, settings, info)
        // While charging, this run also re-seeds the 15-minute
        // charging check chain if it died (code 12) and records an
        // ETA sample — the chain is the watcher while charging, and
        // the worker is its backstop.
        if (info.isCharging) {
            repository.recordChargeSample(
                System.currentTimeMillis(), info.levelPercent, true
            )
            if (!AlarmManagerHelper.isBatteryCheckScheduled(applicationContext)) {
                AlarmManagerHelper.scheduleBatteryCheck(applicationContext)
            }
        }
        // Same run also catches a WiFi change that happened while the
        // app process was dead: the NetworkCallback is gone then, so
        // this is the (late, up to 15-minute) fallback for WiFi alerts.
        ConnectionAlertEngine.checkWifiTransition(applicationContext, settings)
        return Result.success()
    }
}
