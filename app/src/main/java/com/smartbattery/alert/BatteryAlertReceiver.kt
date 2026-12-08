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

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val repository = SettingsRepository(context.applicationContext)
                val settings = repository.settings.first()
                when (intent.action) {
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        repository.clearFired()
                    }
                    Intent.ACTION_BOOT_COMPLETED -> {
                        repository.clearFired()
                        BatteryAlertEngine.scheduleBackupWork(context.applicationContext, settings)
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        val info = BatteryManagerHelper.readCurrent(context.applicationContext)
                        if (info != null) {
                            BatteryAlertEngine.onBatteryChanged(context.applicationContext, settings, info)
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
