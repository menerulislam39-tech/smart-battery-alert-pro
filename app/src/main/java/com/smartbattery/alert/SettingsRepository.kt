package com.smartbattery.alert

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

/** One connection alert (e.g. charger disconnected) with its own switches. */
data class ConnectionAlertSetting(
    val id: String,
    val enabled: Boolean,
    val notification: Boolean,
    val alarm: Boolean,
    val vibration: Boolean
) {
    companion object {
        const val CHARGER_CONNECTED = "charger_connected"
        const val CHARGER_DISCONNECTED = "charger_disconnected"
        const val WIFI_DISCONNECTED = "wifi_disconnected"
        const val WIFI_CONNECTED = "wifi_connected"
        val ALL_IDS = listOf(CHARGER_CONNECTED, CHARGER_DISCONNECTED, WIFI_DISCONNECTED, WIFI_CONNECTED)
    }
}

/** Overheat alert (fixed 40°C threshold, re-arms below 38°C) with its own switches. */
data class OverheatSetting(
    val enabled: Boolean,
    val notification: Boolean,
    val alarm: Boolean,
    val vibration: Boolean
) {
    companion object {
        fun defaults() = OverheatSetting(
            enabled = true,
            notification = true,
            alarm = true,
            vibration = true
        )
    }
}

data class AppSettings(
    val mode: OperatingMode,
    val backupChecking: Boolean,
    val alarmSound: Boolean,
    val alarmToneUri: String?,
    val vibration: Boolean,
    val customPercent: Int,
    val thresholds: List<ThresholdSetting>,
    val connectionAlerts: List<ConnectionAlertSetting>,
    val overheat: OverheatSetting,
    /** Speak threshold alerts out loud in Bengali (TextToSpeech). */
    val voiceAnnounce: Boolean,
    /** Re-remind every 5 minutes while the charger stays in at 100%. */
    val repeatFullReminder: Boolean,
    /**
     * "অ্যাপ সম্পূর্ণ বন্ধ" — local kill switch (Part C, issue 10).
     * True = the app is fully stopped: no background work, no alarm,
     * no notification, no battery use. Previous mode is kept, so
     * turning it back off resumes exactly where the user left off.
     */
    val appFullyStopped: Boolean
) {
    companion object {
        val DEFAULT_PERCENTS = listOf(100)
        fun defaultConnectionAlert(id: String) = when (id) {
            ConnectionAlertSetting.CHARGER_CONNECTED ->
                ConnectionAlertSetting(id, enabled = true, notification = true, alarm = true, vibration = true)
            ConnectionAlertSetting.CHARGER_DISCONNECTED ->
                ConnectionAlertSetting(id, enabled = true, notification = true, alarm = true, vibration = true)
            ConnectionAlertSetting.WIFI_DISCONNECTED ->
                ConnectionAlertSetting(id, enabled = true, notification = true, alarm = false, vibration = true)
            ConnectionAlertSetting.WIFI_CONNECTED ->
                ConnectionAlertSetting(id, enabled = true, notification = true, alarm = false, vibration = true)
            else -> ConnectionAlertSetting(id, enabled = false, notification = true, alarm = false, vibration = true)
        }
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
                    enabled = true,
                    notification = true,
                    // 100% always rings.
                    alarm = true,
                    vibration = true
                )
            },
            connectionAlerts = ConnectionAlertSetting.ALL_IDS.map { defaultConnectionAlert(it) },
            overheat = OverheatSetting.defaults(),
            voiceAnnounce = false,
            repeatFullReminder = true,
            appFullyStopped = false
        )
    }

    fun thresholdFor(percent: Int): ThresholdSetting? =
        thresholds.firstOrNull { it.percent == percent }

    fun connectionAlertFor(id: String): ConnectionAlertSetting? =
        connectionAlerts.firstOrNull { it.id == id }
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
        fun connEnabled(id: String) = booleanPreferencesKey("c_${id}_enabled")
        fun connNotification(id: String) = booleanPreferencesKey("c_${id}_notification")
        fun connAlarm(id: String) = booleanPreferencesKey("c_${id}_alarm")
        fun connVibration(id: String) = booleanPreferencesKey("c_${id}_vibration")
        val OVERHEAT_ENABLED = booleanPreferencesKey("oh_enabled")
        val OVERHEAT_NOTIFICATION = booleanPreferencesKey("oh_notification")
        val OVERHEAT_ALARM = booleanPreferencesKey("oh_alarm")
        val OVERHEAT_VIBRATION = booleanPreferencesKey("oh_vibration")
        /** True while an overheat episode is already alerted (re-arms below 38°C). */
        val OVERHEAT_FIRED = booleanPreferencesKey("oh_fired")
        val VOICE_ANNOUNCE = booleanPreferencesKey("voice_announce")
        val REPEAT_FULL_REMINDER = booleanPreferencesKey("repeat_full_reminder")
        /** "অ্যাপ সম্পূর্ণ বন্ধ" — local kill switch (Part C, issue 10). */
        val APP_FULLY_STOPPED = booleanPreferencesKey("app_fully_stopped")
        /** Finished sessions, newest last: "startMs|startPct|endMs|endPct;...". Max 30. */
        val HISTORY = stringPreferencesKey("charge_history")
        /** Open session, if charging: "startMs|startPct". Absent = no open session. */
        val SESSION_START = stringPreferencesKey("charge_session_start")
        /** Charging-rate samples for the ETA card: "timeMs|percent;...".
            Written by the 15-minute charging check while charging
            (code 12) so the ETA is ready the moment the app reopens
            after a swipe-kill. */
        val CHARGE_SAMPLES = stringPreferencesKey("charge_samples")

        /** Max ETA samples kept (about one sample per % step — far more than an hour of charging). */
        const val MAX_CHARGE_SAMPLES = 120
        /** Last known WiFi+internet state ("on"/"off"); absent = never checked yet. */
        val LAST_WIFI_STATE = stringPreferencesKey("last_wifi_state")
        /** True once the first-launch permission checklist was shown and dismissed. */
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        /** Last kill-switch state fetched from Firebase (cached so the
            manifest receiver and the backup worker can honour it even
            when the app process was never opened). */
        val REMOTE_DISABLED = booleanPreferencesKey("remote_disabled")
        val REMOTE_MESSAGE = stringPreferencesKey("remote_message")
        /** Last update info fetched from Firebase (cached so the
            update banner can show after a restart even without
            internet — refreshed by the live stream and the backup
            worker, at most 15 minutes old). */
        val REMOTE_UPDATE_CODE = longPreferencesKey("remote_update_code")
        val REMOTE_UPDATE_NAME = stringPreferencesKey("remote_update_name")
        val REMOTE_UPDATE_URL = stringPreferencesKey("remote_update_url")
        val REMOTE_UPDATE_NOTES = stringPreferencesKey("remote_update_notes")
        /** Update versionCode the user dismissed — kept, so a restart
            or an offline check never pops the same banner again. */
        val DISMISSED_UPDATE_CODE = longPreferencesKey("dismissed_update_code")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val defaults = AppSettings.defaults()
        // A stored 0 (or an old/corrupt value) would build a 0%
        // threshold that is always "due" — clamp on read, not just on write.
        val custom = (prefs[Keys.CUSTOM_PERCENT] ?: defaults.customPercent).coerceIn(1, 100)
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
                    // A custom % the user typed in is their chosen
                    // alert level: it must ring by default. (It used
                    // to be created with alarm off, so saving e.g.
                    // 85% only showed a notification and never rang.)
                    ?: ThresholdSetting(p, p == custom, true, true, true)
                ThresholdSetting(
                    percent = p,
                    enabled = prefs[Keys.enabled(p)] ?: d.enabled,
                    notification = prefs[Keys.notification(p)] ?: d.notification,
                    alarm = prefs[Keys.alarm(p)] ?: d.alarm,
                    vibration = prefs[Keys.vibration(p)] ?: d.vibration
                )
            },
            connectionAlerts = ConnectionAlertSetting.ALL_IDS.map { id ->
                val d = AppSettings.defaultConnectionAlert(id)
                ConnectionAlertSetting(
                    id = id,
                    enabled = prefs[Keys.connEnabled(id)] ?: d.enabled,
                    notification = prefs[Keys.connNotification(id)] ?: d.notification,
                    alarm = prefs[Keys.connAlarm(id)] ?: d.alarm,
                    vibration = prefs[Keys.connVibration(id)] ?: d.vibration
                )
            },
            overheat = run {
                val d = OverheatSetting.defaults()
                OverheatSetting(
                    enabled = prefs[Keys.OVERHEAT_ENABLED] ?: d.enabled,
                    notification = prefs[Keys.OVERHEAT_NOTIFICATION] ?: d.notification,
                    alarm = prefs[Keys.OVERHEAT_ALARM] ?: d.alarm,
                    vibration = prefs[Keys.OVERHEAT_VIBRATION] ?: d.vibration
                )
            },
            voiceAnnounce = prefs[Keys.VOICE_ANNOUNCE] ?: defaults.voiceAnnounce,
            repeatFullReminder = prefs[Keys.REPEAT_FULL_REMINDER] ?: defaults.repeatFullReminder,
            appFullyStopped = prefs[Keys.APP_FULLY_STOPPED] ?: defaults.appFullyStopped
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
        val value = percent.coerceIn(1, 100)
        val oldCustom = context.dataStore.data.first()[Keys.CUSTOM_PERCENT]
            ?: AppSettings.defaults().customPercent
        // Fired-set housekeeping needs the live level: a new % the
        // level already passed must not ring the moment it is saved,
        // and the old % must not linger in the fired set.
        val info = BatteryManagerHelper.readCurrent(context)
        context.dataStore.edit {
            it[Keys.CUSTOM_PERCENT] = value
            // Saving a custom % means "alert me at this level": turn
            // the threshold itself on, with its alarm, so the user
            // does not also have to find the row in the list and
            // switch its alarm on by hand. This also covers a custom
            // % that matches a built-in one (e.g. 80%), whose
            // built-in default is off. The list switches still win
            // afterwards — turning the alarm off there stays off
            // until the % is saved again.
            it[Keys.enabled(value)] = true
            it[Keys.notification(value)] = true
            it[Keys.alarm(value)] = true
            it[Keys.vibration(value)] = true
            val fired = it[Keys.FIRED].orEmpty()
                .split(",").mapNotNull { s -> s.toIntOrNull() }.toMutableSet()
            if (oldCustom != value) fired.remove(oldCustom)
            val level = info?.levelPercent ?: -1
            if (level >= 0) {
                val alreadyPassed = if (info?.isCharging == true) level >= value else level <= value
                if (alreadyPassed) fired += value else fired.remove(value)
            }
            it[Keys.FIRED] = fired.joinToString(",")
        }
    }

    suspend fun setThreshold(setting: ThresholdSetting) {
        context.dataStore.edit {
            it[Keys.enabled(setting.percent)] = setting.enabled
            it[Keys.notification(setting.percent)] = setting.notification
            it[Keys.alarm(setting.percent)] = setting.alarm
            it[Keys.vibration(setting.percent)] = setting.vibration
        }
    }

    suspend fun setConnectionAlert(setting: ConnectionAlertSetting) {
        context.dataStore.edit {
            it[Keys.connEnabled(setting.id)] = setting.enabled
            it[Keys.connNotification(setting.id)] = setting.notification
            it[Keys.connAlarm(setting.id)] = setting.alarm
            it[Keys.connVibration(setting.id)] = setting.vibration
        }
    }

    suspend fun setOverheat(setting: OverheatSetting) {
        context.dataStore.edit {
            it[Keys.OVERHEAT_ENABLED] = setting.enabled
            it[Keys.OVERHEAT_NOTIFICATION] = setting.notification
            it[Keys.OVERHEAT_ALARM] = setting.alarm
            it[Keys.OVERHEAT_VIBRATION] = setting.vibration
        }
    }

    suspend fun setVoiceAnnounce(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VOICE_ANNOUNCE] = enabled }
    }

    suspend fun setRepeatFullReminder(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REPEAT_FULL_REMINDER] = enabled }
    }

    /** "অ্যাপ সম্পূর্ণ বন্ধ" flag (Part C, issue 10). The ViewModel's
        toggle handler does the actual stopping/resuming (cancel work,
        stop alarm, unregister monitor); this only persists the flag. */
    val appFullyStopped: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.APP_FULLY_STOPPED] ?: false
    }

    suspend fun setAppFullyStopped(stopped: Boolean) {
        context.dataStore.edit { it[Keys.APP_FULLY_STOPPED] = stopped }
    }

    /** True once the first-launch permission checklist was shown and dismissed. */
    val setupDone: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SETUP_DONE] ?: false
    }

    suspend fun setSetupDone(done: Boolean) {
        context.dataStore.edit { it[Keys.SETUP_DONE] = done }
    }

    /** Last known kill-switch state from Firebase (false = app is on). */
    val remoteDisabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.REMOTE_DISABLED] ?: false
    }

    val remoteMessage: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.REMOTE_MESSAGE].orEmpty()
    }

    suspend fun setRemoteStatus(disabled: Boolean, message: String) {
        context.dataStore.edit {
            it[Keys.REMOTE_DISABLED] = disabled
            it[Keys.REMOTE_MESSAGE] = message
        }
    }

    /** Last update info fetched from Firebase, or null if never fetched. */
    val remoteUpdate: Flow<UpdateInfo?> = context.dataStore.data.map { prefs ->
        val code = prefs[Keys.REMOTE_UPDATE_CODE] ?: return@map null
        val url = prefs[Keys.REMOTE_UPDATE_URL] ?: return@map null
        UpdateInfo(
            versionCode = code,
            versionName = prefs[Keys.REMOTE_UPDATE_NAME].orEmpty(),
            apkUrl = url,
            notes = prefs[Keys.REMOTE_UPDATE_NOTES].orEmpty()
        )
    }

    suspend fun setRemoteUpdate(info: UpdateInfo) {
        context.dataStore.edit {
            it[Keys.REMOTE_UPDATE_CODE] = info.versionCode
            it[Keys.REMOTE_UPDATE_NAME] = info.versionName
            it[Keys.REMOTE_UPDATE_URL] = info.apkUrl
            it[Keys.REMOTE_UPDATE_NOTES] = info.notes
        }
    }

    /** True while an overheat episode is already alerted. */
    val overheatFired: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.OVERHEAT_FIRED] ?: false
    }

    suspend fun setOverheatFired(fired: Boolean) {
        context.dataStore.edit { it[Keys.OVERHEAT_FIRED] = fired }
    }

    /** Finished charging sessions, newest first. */
    val chargeHistory: Flow<List<ChargeSession>> = context.dataStore.data.map { prefs ->
        parseHistory(prefs[Keys.HISTORY].orEmpty()).sortedByDescending { it.startMs }
    }

    /** True when a charging session is open (charger plugged in). */
    suspend fun hasOpenChargeSession(): Boolean {
        val prefs = context.dataStore.data.first()
        return prefs[Keys.SESSION_START] != null
    }

    /** Opens a session, unless one is already open. */
    suspend fun startChargeSession(nowMs: Long, levelPercent: Int) {
        context.dataStore.edit {
            if (it[Keys.SESSION_START] == null) {
                it[Keys.SESSION_START] = "$nowMs|$levelPercent"
            }
        }
    }

    /** Closes the open session and appends it to the history (last 30 kept). */
    suspend fun endChargeSession(nowMs: Long, levelPercent: Int) {
        context.dataStore.edit {
            val start = it[Keys.SESSION_START] ?: return@edit
            val parts = start.split("|")
            // A corrupt stored session must not stick forever: drop
            // the key so future sessions can start again.
            val startMs = parts.getOrNull(0)?.toLongOrNull() ?: run {
                it.remove(Keys.SESSION_START)
                return@edit
            }
            val startPercent = parts.getOrNull(1)?.toIntOrNull() ?: run {
                it.remove(Keys.SESSION_START)
                return@edit
            }
            val sessions = parseHistory(it[Keys.HISTORY].orEmpty()).toMutableList()
            sessions += ChargeSession(startMs, startPercent, nowMs, levelPercent)
            it[Keys.HISTORY] = sessions.takeLast(30).joinToString(";") { s ->
                "${s.startMs}|${s.startPercent}|${s.endMs}|${s.endPercent}"
            }
            it.remove(Keys.SESSION_START)
        }
    }

    suspend fun clearChargeHistory() {
        context.dataStore.edit { it.remove(Keys.HISTORY) }
    }

    /**
     * Charging-rate samples for the ETA card (code 11): the level
     * samples the dashboard ETA is computed from. They used to live
     * only in the ViewModel's memory, so a swipe-kill wiped them and
     * the ETA showed "Calculating…" until new samples grew after
     * reopening. The 15-minute charging check writes them while
     * charging (code 12); the ViewModel reads them back on launch.
     * Encoding mirrors the history key: "timeMs|percent;...".
     */
    suspend fun loadChargeSamples(): List<Pair<Long, Int>> {
        val parsed = parseChargeSamples(
            context.dataStore.data.first()[Keys.CHARGE_SAMPLES].orEmpty()
        )
        val now = System.currentTimeMillis()
        return parsed.filter { it.first >= now - ChargingEstimator.RETENTION_MS }
            .takeLast(Keys.MAX_CHARGE_SAMPLES)
    }

    /** Records one charging sample. A non-charging reading clears the
     * stored samples (a new session starts fresh, like the ViewModel).
     * Same % as the last stored sample = no-op, so no duplicates can
     * grow. Only the charging check writes — the ViewModel only reads
     * on launch — so two writers can never race each other. */
    suspend fun recordChargeSample(nowMs: Long, percent: Int, isCharging: Boolean) {
        context.dataStore.edit { prefs ->
            if (!isCharging || percent < 0) {
                if (prefs.contains(Keys.CHARGE_SAMPLES)) prefs.remove(Keys.CHARGE_SAMPLES)
                return@edit
            }
            val stored = parseChargeSamples(prefs[Keys.CHARGE_SAMPLES].orEmpty())
            if (stored.lastOrNull()?.second == percent) return@edit
            val updated = (stored + (nowMs to percent))
                .filter { it.first >= nowMs - ChargingEstimator.RETENTION_MS }
                .takeLast(Keys.MAX_CHARGE_SAMPLES)
            prefs[Keys.CHARGE_SAMPLES] = updated.joinToString(";") { "${it.first}|${it.second}" }
        }
    }

    private fun parseChargeSamples(raw: String): List<Pair<Long, Int>> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            val time = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val percent = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            if (percent !in 0..100) null else time to percent
        }.sortedBy { it.first }
    }

    private fun parseHistory(raw: String): List<ChargeSession> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            val startMs = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val startPercent = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            val endMs = parts.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
            val endPercent = parts.getOrNull(3)?.toIntOrNull() ?: return@mapNotNull null
            ChargeSession(startMs, startPercent, endMs, endPercent)
        }
    }

    /** Last known WiFi+internet state, or null if never checked yet. */
    val lastWifiState: Flow<Boolean?> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.LAST_WIFI_STATE]) {
            "on" -> true
            "off" -> false
            else -> null
        }
    }

    suspend fun setLastWifiState(connected: Boolean) {
        context.dataStore.edit { it[Keys.LAST_WIFI_STATE] = if (connected) "on" else "off" }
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

    /** Update versionCode the user dismissed, or null if none. */
    val dismissedUpdateCode: Flow<Long?> = context.dataStore.data.map { prefs ->
        prefs[Keys.DISMISSED_UPDATE_CODE]
    }

    suspend fun setDismissedUpdateCode(code: Long?) {
        context.dataStore.edit {
            if (code == null) it.remove(Keys.DISMISSED_UPDATE_CODE)
            else it[Keys.DISMISSED_UPDATE_CODE] = code
        }
    }

    suspend fun resetToDefaults() {
        // Reset ONLY the settings — never the history, the open
        // session, the remote kill-switch/update cache, the setup
        // flag, or the fired set. The old version cleared the whole
        // store: the admin kill-switch cache vanished (fail-open, so
        // the app came back on until the next fetch) and the
        // first-launch checklist re-appeared.
        context.dataStore.edit { prefs ->
            // Read the custom % BEFORE removing it — its threshold
            // keys (t_<old>_*) must be reset too.
            val custom = prefs[Keys.CUSTOM_PERCENT]
                ?: AppSettings.defaults().customPercent
            prefs.remove(Keys.MODE)
            prefs.remove(Keys.BACKUP)
            prefs.remove(Keys.ALARM_SOUND)
            prefs.remove(Keys.ALARM_TONE)
            prefs.remove(Keys.VIBRATION)
            prefs.remove(Keys.CUSTOM_PERCENT)
            prefs.remove(Keys.VOICE_ANNOUNCE)
            prefs.remove(Keys.REPEAT_FULL_REMINDER)
            prefs.remove(Keys.APP_FULLY_STOPPED)
            (AppSettings.DEFAULT_PERCENTS + custom).distinct().forEach { p ->
                prefs.remove(Keys.enabled(p))
                prefs.remove(Keys.notification(p))
                prefs.remove(Keys.alarm(p))
                prefs.remove(Keys.vibration(p))
            }
            ConnectionAlertSetting.ALL_IDS.forEach { id ->
                prefs.remove(Keys.connEnabled(id))
                prefs.remove(Keys.connNotification(id))
                prefs.remove(Keys.connAlarm(id))
                prefs.remove(Keys.connVibration(id))
            }
            prefs.remove(Keys.OVERHEAT_ENABLED)
            prefs.remove(Keys.OVERHEAT_NOTIFICATION)
            prefs.remove(Keys.OVERHEAT_ALARM)
            prefs.remove(Keys.OVERHEAT_VIBRATION)
        }
    }
}
