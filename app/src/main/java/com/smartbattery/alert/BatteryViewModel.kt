package com.smartbattery.alert

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BatteryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application.applicationContext)

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings.defaults())

    private val _battery = MutableStateFlow(BatteryInfo.UNKNOWN)
    val battery: StateFlow<BatteryInfo> = _battery

    private val _chargingEstimate = MutableStateFlow<ChargingEstimate>(ChargingEstimate.NotCharging)
    val chargingEstimate: StateFlow<ChargingEstimate> = _chargingEstimate

    /** Level samples (time + %) kept only while charging, for the ETA rate. */
    private val chargeSamples = ArrayDeque<Pair<Long, Int>>()

    private val _alarmPlaying = MutableStateFlow(false)
    val alarmPlaying: StateFlow<Boolean> = _alarmPlaying

    private val _notificationPermission = MutableStateFlow(
        NotificationHelper.hasPermission(application.applicationContext)
    )
    val notificationPermission: StateFlow<Boolean> = _notificationPermission

    /** Dynamic receiver: ACTION_BATTERY_CHANGED is sticky and only works this way. */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                val info = BatteryManagerHelper.fromIntent(intent, context.applicationContext)
                _battery.value = info
                updateEstimate(info)
                BatteryAlertEngine.handleReading(context.applicationContext, info)
            }
        }
    }

    init {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        application.applicationContext.registerReceiver(batteryReceiver, filter)
        refreshNow()
        NotificationHelper.createChannels(application.applicationContext)
        viewModelScope.launch {
            // Follow the real settings: if the user turns backup checking
            // off, the work must be cancelled even without another tap.
            settings.collect { current ->
                BatteryAlertEngine.scheduleBackupWork(
                    application.applicationContext,
                    current
                )
            }
        }
    }

    override fun onCleared() {
        runCatching {
            getApplication<Application>().applicationContext.unregisterReceiver(batteryReceiver)
        }
        super.onCleared()
    }

    /** Manual Check Now — the only check that happens in BACKGROUND OFF mode. */
    fun refreshNow() {
        val info = BatteryManagerHelper.readCurrent(getApplication())
        if (info != null) {
            _battery.value = info
            updateEstimate(info)
        }
        _notificationPermission.value =
            NotificationHelper.hasPermission(getApplication())
        _alarmPlaying.value = AlarmManagerHelper.isPlaying
    }

    /**
     * Feeds one battery reading into the ETA sampler. Samples are kept
     * only while charging; unplugging (or a level drop) clears them so a
     * new charging session never inherits the old session's rate.
     */
    private fun updateEstimate(info: BatteryInfo) {
        val now = System.currentTimeMillis()
        if (!info.isCharging || info.isFull || info.levelPercent < 0) {
            chargeSamples.clear()
            _chargingEstimate.value = ChargingEstimate.NotCharging
            return
        }
        val last = chargeSamples.lastOrNull()
        if (last != null && info.levelPercent < last.second) chargeSamples.clear()
        if (chargeSamples.lastOrNull()?.second != info.levelPercent) {
            chargeSamples.addLast(now to info.levelPercent)
        }
        while (chargeSamples.isNotEmpty() &&
            chargeSamples.first().first < now - ChargingEstimator.WINDOW_MS
        ) {
            chargeSamples.removeFirst()
        }
        val enabledThresholds = settings.value.thresholds
            .filter { it.enabled }
            .map { it.percent }
        _chargingEstimate.value = ChargingEstimator.estimate(
            samples = chargeSamples.toList(),
            levelPercent = info.levelPercent,
            enabledThresholds = enabledThresholds,
            nowMs = now,
            currentMa = info.chargingCurrentMa,
            voltageVolts = info.voltageVolts
        )
    }

    fun setMode(mode: OperatingMode) {
        viewModelScope.launch {
            repository.setMode(mode)
            val context = getApplication<Application>().applicationContext
            if (mode == OperatingMode.BACKGROUND_OFF) {
                BatteryAlertEngine.cancelBackupWork(context)
            } else {
                BatteryAlertEngine.scheduleBackupWork(context, settings.value)
            }
        }
    }

    fun setBackupChecking(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBackupChecking(enabled)
            val context = getApplication<Application>().applicationContext
            if (enabled && settings.value.mode == OperatingMode.SMART_EVENT) {
                BatteryAlertEngine.scheduleBackupWork(context, settings.value)
            } else {
                BatteryAlertEngine.cancelBackupWork(context)
            }
        }
    }

    fun setThreshold(setting: ThresholdSetting) {
        viewModelScope.launch { repository.setThreshold(setting) }
    }

    fun setAlarmSound(enabled: Boolean) {
        viewModelScope.launch { repository.setAlarmSound(enabled) }
    }

    fun setAlarmToneUri(uri: String?) {
        viewModelScope.launch { repository.setAlarmToneUri(uri) }
    }

    fun setVibration(enabled: Boolean) {
        viewModelScope.launch { repository.setVibration(enabled) }
    }

    fun setCustomPercent(percent: Int) {
        viewModelScope.launch { repository.setCustomPercent(percent) }
    }

    fun testNotification() {
        val context = getApplication<Application>().applicationContext
        if (!NotificationHelper.hasPermission(context)) return
        NotificationHelper.showBatteryNotification(
            context,
            "Test notification",
            "Battery alerts are working · ${battery.value.levelPercent}%"
        )
    }

    fun testAlarm() {
        val context = getApplication<Application>().applicationContext
        val tone = AlarmManagerHelper.alarmToneUri(context, settings.value.alarmToneUri)
        AlarmManagerHelper.startAlarm(context, tone)
        _alarmPlaying.value = true
    }

    fun stopAlarm() {
        AlarmManagerHelper.stopAlarm()
        AlarmManagerHelper.stopAlarmService(getApplication())
        _alarmPlaying.value = false
    }

    fun resetSettings() {
        viewModelScope.launch {
            repository.resetToDefaults()
            BatteryAlertEngine.cancelBackupWork(getApplication())
        }
    }
}
