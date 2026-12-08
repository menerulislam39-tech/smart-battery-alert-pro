package com.smartbattery.alert.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartbattery.alert.AlarmManagerHelper
import com.smartbattery.alert.BatteryAlertEngine
import com.smartbattery.alert.BatteryManagerHelper
import com.smartbattery.alert.ConnectionAlertEngine
import com.smartbattery.alert.FirebaseControl
import com.smartbattery.alert.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Optional backup check, at most once every 15 minutes (the WorkManager
 * minimum). It only re-reads the battery once per run — no polling,
 * no foreground service. If the app was killed, this is what can still
 * catch a missed 100% alert. Disabled automatically in BACKGROUND OFF
 * mode and when the user turns backup checking off.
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
        // Admin kill switch (cached): while off, the backup check does nothing.
        if (repository.remoteDisabled.first()) return Result.success()
        val info = BatteryManagerHelper.readCurrent(applicationContext) ?: return Result.success()
        val settings = repository.settings.first()
        BatteryAlertEngine.onBatteryChanged(applicationContext, settings, info)
        // Same run also catches a WiFi change that happened while the
        // app process was dead: the NetworkCallback is gone then, so
        // this is the (late, up to 15-minute) fallback for WiFi alerts.
        ConnectionAlertEngine.checkWifiTransition(applicationContext, settings)
        return Result.success()
    }
}
