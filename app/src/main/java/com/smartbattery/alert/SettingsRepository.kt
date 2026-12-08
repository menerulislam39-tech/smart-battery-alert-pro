package com.smartbattery.alert

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_battery_alert")

enum class OperatingMode { BACKGROUND_OFF, SMART_EVENT }

/** One alert threshold (e.g. 100%) with its own switches. */
data class ThresholdSetting(
    val percent: Int,
    val enabled: Boolean,
    val notification: Boolean,
    val alarm: Boolean,
    val vibration: Boolean
)

data class AppSettings(
    val mode: OperatingMode,
    val backupChecking: Boolean,
    val alarmSound: Boolean,
    val alarmToneUri: String?,
    val vibration: Boolean,
    val customPercent: Int,
    val thresholds: List<ThresholdSetting>
) {
    companion object {
        val DEFAULT_PERCENTS = listOf(100, 95, 90, 80, 70, 60, 50, 30, 20, 15, 10)
        fun defaults() = AppSettings(
            mode = OperatingMode.SMART_EVENT,
            backupChecking = true,
            alarmSound = true,
            alarmToneUri = null,
            vibration = true,
            customPercent = 85,
            thresholds = DEFAULT_PERCENTS.map {
                ThresholdSetting(
                    percent = it,
                    enabled = it == 100 || it == 20 || it == 15 || it == 10,
                    notification = true,
                    alarm = it == 100,
                    vibration = true
                )
            }
        )
    }

    fun thresholdFor(percent: Int): ThresholdSetting? =
        thresholds.firstOrNull { it.percent == percent }
            ?: if (percent == customPercent) ThresholdSetting(percent, true, true, percent == 100, true) else null
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val BACKUP = booleanPreferencesKey("backup_checking")
        val ALARM_SOUND = booleanPreferencesKey("alarm_sound")
        val ALARM_TONE = stringPreferencesKey("alarm_tone_uri")
        val VIBRATION = booleanPreferencesKey("vibration")
        val CUSTOM_PERCENT = intPreferencesKey("custom_percent")
        val FIRED = stringPreferencesKey("fired_thresholds")
        fun enabled(p: Int) = booleanPreferencesKey("t_${p}_enabled")
        fun notification(p: Int) = booleanPreferencesKey("t_${p}_notification")
        fun alarm(p: Int) = booleanPreferencesKey("t_${p}_alarm")
        fun vibration(p: Int) = booleanPreferencesKey("t_${p}_vibration")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val defaults = AppSettings.defaults()
        val custom = prefs[Keys.CUSTOM_PERCENT] ?: defaults.customPercent
        val percents = (AppSettings.DEFAULT_PERCENTS + custom).distinct().sortedDescending()
        defaults.copy(
            mode = runCatching {
                OperatingMode.valueOf(prefs[Keys.MODE] ?: defaults.mode.name)
            }.getOrDefault(defaults.mode),
            backupChecking = prefs[Keys.BACKUP] ?: defaults.backupChecking,
            alarmSound = prefs[Keys.ALARM_SOUND] ?: defaults.alarmSound,
            alarmToneUri = prefs[Keys.ALARM_TONE],
            vibration = prefs[Keys.VIBRATION] ?: defaults.vibration,
            customPercent = custom,
            thresholds = percents.map { p ->
                val d = defaults.thresholdFor(p)
                    ?: ThresholdSetting(p, p == custom, true, false, true)
                ThresholdSetting(
                    percent = p,
                    enabled = prefs[Keys.enabled(p)] ?: d.enabled,
                    notification = prefs[Keys.notification(p)] ?: d.notification,
                    alarm = prefs[Keys.alarm(p)] ?: d.alarm,
                    vibration = prefs[Keys.vibration(p)] ?: d.vibration
                )
            }
        )
    }

    suspend fun setMode(mode: OperatingMode) {
        context.dataStore.edit { it[Keys.MODE] = mode.name }
    }

    suspend fun setBackupChecking(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKUP] = enabled }
    }

    suspend fun setAlarmSound(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALARM_SOUND] = enabled }
    }

    suspend fun setAlarmToneUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.ALARM_TONE) else it[Keys.ALARM_TONE] = uri
        }
    }

    suspend fun setVibration(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION] = enabled }
    }

    suspend fun setCustomPercent(percent: Int) {
        context.dataStore.edit { it[Keys.CUSTOM_PERCENT] = percent.coerceIn(1, 100) }
    }

    suspend fun setThreshold(setting: ThresholdSetting) {
        context.dataStore.edit {
            it[Keys.enabled(setting.percent)] = setting.enabled
            it[Keys.notification(setting.percent)] = setting.notification
            it[Keys.alarm(setting.percent)] = setting.alarm
            it[Keys.vibration(setting.percent)] = setting.vibration
        }
    }

    /** Thresholds already alerted in the current charging cycle, persisted so a restart cannot re-fire them. */
    val firedThresholds: Flow<Set<Int>> = context.dataStore.data.map { prefs ->
        prefs[Keys.FIRED].orEmpty().split(",").mapNotNull { it.toIntOrNull() }.toSet()
    }

    suspend fun markFired(percent: Int) {
        context.dataStore.edit {
            val current = it[Keys.FIRED].orEmpty().split(",").mapNotNull { s -> s.toIntOrNull() }.toMutableSet()
            current += percent
            it[Keys.FIRED] = current.joinToString(",")
        }
    }

    /** Call on charger disconnect, or when the level drops below a fired threshold. */
    suspend fun clearFired() {
        context.dataStore.edit { it.remove(Keys.FIRED) }
    }

    suspend fun resetToDefaults() {
        context.dataStore.edit { it.clear() }
    }
}
