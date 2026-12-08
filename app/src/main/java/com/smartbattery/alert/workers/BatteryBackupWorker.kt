package com.smartbattery.alert.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartbattery.alert.BatteryAlertEngine
import com.smartbattery.alert.BatteryManagerHelper
import com.smartbattery.alert.ConnectionAlertEngine
import com.smartbattery.alert.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Optional backup check, at most once every 15 minutes (the WorkManager
 * minimum). It only re-reads the battery once per run — no polling,
 * no foreground service. If the app was killed, this is what can still
 * catch a missed 100% alert. Disabled automatically in BACKGROUND OFF
 * mode and when the user turns backup checking off.
 */
class BatteryBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = SettingsRepository(applicationContext)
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
