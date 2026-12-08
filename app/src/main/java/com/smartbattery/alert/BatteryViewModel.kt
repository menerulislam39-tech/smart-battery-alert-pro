package com.smartbattery.alert

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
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

    /** Finished charging sessions, newest first. */
    val history: StateFlow<List<ChargeSession>> = repository.chargeHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _updateAvailable = MutableStateFlow<UpdateInfo?>(null)
    val updateAvailable: StateFlow<UpdateInfo?> = _updateAvailable

    /** Last update-check result, in Bengali (shown in Settings). */
    private val _updateCheckStatus = MutableStateFlow<String?>(null)
    val updateCheckStatus: StateFlow<String?> = _updateCheckStatus

    private val _updateDownloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val updateDownloadState: StateFlow<UpdateDownloadState> = _updateDownloadState

    /** Level samples (time + %) kept only while charging, for the ETA rate. */
    private val chargeSamples = ArrayDeque<Pair<Long, Int>>()

    private val _alarmPlaying = MutableStateFlow(false)
    val alarmPlaying: StateFlow<Boolean> = _alarmPlaying

    private val _notificationPermission = MutableStateFlow(
        NotificationHelper.hasPermission(application.applicationContext)
    )
    val notificationPermission: StateFlow<Boolean> = _notificationPermission

    /**
     * True once the first-launch permission checklist was shown and
     * dismissed. Null until DataStore has loaded — MainActivity waits
     * for a real value instead of treating "not loaded yet" as false.
     */
    val setupDone: StateFlow<Boolean?> = repository.setupDone
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Live permission states for the Setup checklist (re-checked in refreshNow). */
    private val _batteryOptimizationExempt = MutableStateFlow(
        PermissionChecker.isIgnoringBatteryOptimizations(application.applicationContext)
    )
    val batteryOptimizationExempt: StateFlow<Boolean> = _batteryOptimizationExempt

    private val _fullScreenIntentAllowed = MutableStateFlow(
        PermissionChecker.canUseFullScreenIntent(application.applicationContext)
    )
    val fullScreenIntentAllowed: StateFlow<Boolean> = _fullScreenIntentAllowed

    /**
     * Overlay ("Display over other apps") state. This used to be read
     * straight from the system inside MainActivity's composition — a
     * plain read that only re-ran when some OTHER state triggered a
     * recomposition. Returning from the overlay settings page calls
     * refreshNow(), but if no other permission flow changed value,
     * StateFlow emitted nothing, nothing recomposed, and the checklist
     * kept showing "not granted" even after the user tapped Allow —
     * exactly the "Allow চাপলেও চালু হয় না" report. As a flow it is
     * re-checked in refreshNow() like every other permission, so the
     * row (and the launch gating in MainActivity) follows the real
     * system state.
     */
    private val _overlayGranted = MutableStateFlow(
        PermissionChecker.canDrawOverlays(application.applicationContext)
    )
    val overlayGranted: StateFlow<Boolean> = _overlayGranted

    private val _canInstallUnknownApps = MutableStateFlow(
        PermissionChecker.canInstallUnknownApps(application.applicationContext)
    )
    val canInstallUnknownApps: StateFlow<Boolean> = _canInstallUnknownApps

    fun setSetupDone() {
        viewModelScope.launch { repository.setSetupDone(true) }
    }

    /** Admin kill switch from Firebase (null = not checked yet). */
    private val _remoteStatus = MutableStateFlow<RemoteStatus?>(null)
    val remoteStatus: StateFlow<RemoteStatus?> = _remoteStatus

    /** Update version the user dismissed — the live stream must not
        pop the same banner up again after every reconnect. Persisted
        in DataStore (not just memory): a restart or an offline check
        must not bring a dismissed banner back. */
    private var dismissedUpdateCode: Long? = null

    /** True once DataStore has delivered the real settings. Until
        then the StateFlow holds AppSettings.defaults() — SMART_EVENT
        with "fully stopped = false" — and a battery reading arriving
        in that window could fire an alarm the user actually turned
        off. The battery receiver and the live stream wait for this. */
    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded

    /** Live Firebase stream job: only while the main screen is open. */
    @Volatile
    private var streamJob: Job? = null

    /**
     * Alarm-state poll job: only while the main screen is open.
     * The real alarm is played by AlarmService through
     * AlarmManagerHelper's shared player, and the engine path never
     * told this ViewModel — so [alarmPlaying] used to stay false
     * while a real alarm rang and the Dashboard "Stop Alarm" button
     * stayed disabled. Re-reading the player once a second keeps
     * the button (and the "Alarm: RINGING" row) true to life.
     */
    @Volatile
    private var alarmPollJob: Job? = null

    /** Starts the Firebase live stream (SSE): an admin change to the
        kill switch or the update arrives at once, no reopening, no
        polling. Safe to call twice — the old stream is cancelled
        first. Stopped by [stopLiveStream] when the screen closes.
        Also starts the alarm-state poll, so a real (engine-driven)
        alarm enables the Dashboard "Stop Alarm" button within a
        second of starting to ring.
        Waits for the real settings first: on a cold start the
        defaults would say "fully stopped = false" even when the user
        actually stopped the app. */
    fun startLiveStream() {
        stopLiveStream()
        streamJob = viewModelScope.launch(Dispatchers.IO) {
            // Use the freshly read settings for the gate below, not
            // settings.value: the StateFlow updates on its own
            // collector, so right after a toggle (e.g. fully-stopped
            // switched back off) settings.value can still hold the
            // old value and this stream would wrongly never start
            // until the next foreground.
            val freshSettings = repository.settings.first()
            _settingsLoaded.value = true
            // Fully-stopped app must not open the stream (or the alarm
            // poll) when the screen comes back — the toggle handler
            // restarts it explicitly when re-enabled.
            if (freshSettings.appFullyStopped) return@launch
            startAlarmPoll()
            FirebaseControl.streamControl(
                onStatus = { status ->
                    _remoteStatus.value = status
                    viewModelScope.launch {
                        repository.setRemoteStatus(!status.enabled, status.message)
                        if (!status.enabled) {
                            AlarmManagerHelper.stopAlarm()
                            AlarmManagerHelper.stopAlarmService(getApplication())
                            AlarmManagerHelper.cancelFullReminder(getApplication())
                        }
                    }
                },
                onUpdate = { remote -> applyRemoteUpdate(remote) },
                isActive = { streamJob?.isActive == true }
            )
        }
    }

    /** Stops the live stream (screen closed / app backgrounded) and
        the alarm-state poll with it. */
    fun stopLiveStream() {
        streamJob?.cancel()
        streamJob = null
        alarmPollJob?.cancel()
        alarmPollJob = null
    }

    /**
     * Re-reads the shared alarm player once a second while the main
     * screen is open. Only the player knows whether a real alarm is
     * ringing (the engine starts it through AlarmService, without
     * going through this ViewModel), so the Dashboard "Stop Alarm"
     * button and the "Alarm: RINGING" row follow this value.
     * runCatching: isPlaying can throw if the player was just
     * released on another thread — that means "not playing".
     */
    private fun startAlarmPoll() {
        alarmPollJob?.cancel()
        alarmPollJob = viewModelScope.launch {
            while (true) {
                _alarmPlaying.value =
                    runCatching { AlarmManagerHelper.isPlaying }.getOrDefault(false)
                delay(1_000)
            }
        }
    }

    /** Shows the update banner for a live-streamed update, unless the
        user already dismissed this version. Also caches it, so the
        banner can still show after a restart without internet. */
    private fun applyRemoteUpdate(remote: UpdateInfo) {
        val installed = AppUpdater.installedVersionCode(getApplication())
        if (remote.versionCode <= installed) return
        if (remote.versionCode == dismissedUpdateCode) return
        viewModelScope.launch {
            // The persisted dismissal wins over the in-memory one
            // (a restart clears the memory, not the store).
            if (remote.versionCode == repository.dismissedUpdateCode.first()) return@launch
            _updateAvailable.value = remote
        }
        viewModelScope.launch { repository.setRemoteUpdate(remote) }
    }

    /** Reads the admin kill switch from Firebase. Fail-open: on any
        error the previous state stays, so an offline phone never kills
        the app. While off, a ringing alarm is stopped right away. */
    fun checkRemoteStatus() {
        viewModelScope.launch {
            val status = FirebaseControl.fetchStatus() ?: return@launch
            _remoteStatus.value = status
            repository.setRemoteStatus(!status.enabled, status.message)
            if (!status.enabled) {
                AlarmManagerHelper.stopAlarm()
                AlarmManagerHelper.stopAlarmService(getApplication())
                AlarmManagerHelper.cancelFullReminder(getApplication())
            }
        }
    }

    /** Dynamic receiver: ACTION_BATTERY_CHANGED is sticky and only works this way. */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                // Fully stopped: do nothing at all on battery events —
                // no state, estimate, widget, or tracker work, so a
                // stopped app costs zero battery. (The engine, the
                // manifest receiver, and the backup worker gate on the
                // same flag; the receiver stays registered so Smart
                // Event Mode alarms still fire promptly when running.)
                if (settings.value.appFullyStopped) return
                val info = BatteryManagerHelper.fromIntent(intent, context.applicationContext)
                _battery.value = info
                updateEstimate(info)
                // The display updates right away, but firing and
                // history wait for the real settings: before DataStore
                // loads, settings.value is only the defaults, and a
                // stopped/BACKGROUND_OFF app must not fire or record.
                if (settingsLoaded.value) {
                    BatteryAlertEngine.handleReading(context.applicationContext, info)
                    viewModelScope.launch {
                        ChargeSessionTracker.onReading(context.applicationContext, info)
                    }
                }
                BatteryWidgetProvider.updateAll(context.applicationContext, info)
            }
        }
    }

    init {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        application.applicationContext.registerReceiver(batteryReceiver, filter)
        // ETA samples (code 11): the charging check persists the
        // charging-rate samples while charging (code 12: the
        // 15-minute check chain, not the removed always-on service),
        // so the ETA is ready the moment the app reopens after a
        // swipe-kill instead of "Calculating…" until new samples grow. Merge with anything
        // sampled since launch (the sticky delivery may have run
        // first): time order, no duplicate % steps. The merge runs on
        // the main thread, like updateEstimate, so the deque is never
        // touched from two threads at once.
        viewModelScope.launch {
            val stored = repository.loadChargeSamples()
            if (stored.isNotEmpty()) {
                val merged = (chargeSamples + stored)
                    .sortedBy { it.first }
                    .fold(ArrayDeque<Pair<Long, Int>>()) { acc, s ->
                        if (acc.lastOrNull()?.second != s.second) acc.addLast(s)
                        acc
                    }
                while (merged.isNotEmpty() &&
                    merged.first().first < System.currentTimeMillis() - ChargingEstimator.RETENTION_MS
                ) merged.removeFirst()
                chargeSamples.clear()
                chargeSamples.addAll(merged)
                if (_battery.value.levelPercent >= 0) updateEstimate(_battery.value)
            }
        }
        refreshNow()
        NotificationHelper.createChannels(application.applicationContext)
        // "Loaded" flips on the first real DataStore emission — the
        // StateFlow's initial defaults must never count as loaded.
        viewModelScope.launch {
            repository.settings.first()
            _settingsLoaded.value = true
        }
        // Auto-check for an app update once per launch (silent when
        // offline or up to date — no tracking, just one version.json GET).
        checkForUpdate(manual = false)
        viewModelScope.launch {
            // Follow the real settings: if the user turns backup checking
            // off, the work must be cancelled even without another tap.
            settings.collect { current ->
                BatteryAlertEngine.scheduleBackupWork(
                    application.applicationContext,
                    current
                )
                // Charging check chain (code 12): seed it here too —
                // the app may open while already charging, and no
                // POWER_CONNECTED broadcast will come then. Only in
                // Smart Event Mode, never when fully stopped. The
                // isBatteryCheckScheduled guard makes this a no-op
                // when the chain is already pending, so the collector
                // firing on every settings change never resets the
                // 15-minute cadence.
                if (current.mode == OperatingMode.SMART_EVENT && !current.appFullyStopped) {
                    val info = BatteryManagerHelper.readCurrent(application.applicationContext)
                    if (info?.isCharging == true &&
                        !AlarmManagerHelper.isBatteryCheckScheduled(application.applicationContext)
                    ) {
                        AlarmManagerHelper.scheduleBatteryCheck(application.applicationContext)
                    }
                }
                // WiFi connection alerts need the NetworkCallback alive:
                // register it in Smart Event Mode, unregister it in
                // Background OFF mode (which promises no automatic checks).
                if (current.mode == OperatingMode.SMART_EVENT && !current.appFullyStopped) {
                    ConnectionMonitor.register(application.applicationContext)
                } else {
                    ConnectionMonitor.unregister(application.applicationContext)
                }
            }
        }
    }

    override fun onCleared() {
        streamJob?.cancel()
        alarmPollJob?.cancel()
        runCatching {
            getApplication<Application>().applicationContext.unregisterReceiver(batteryReceiver)
        }
        // The ViewModel owns the WiFi callback while the app is open;
        // after a swipe-away the 15-minute charging check (while
        // charging) and the 15-minute backup worker (while
        // discharging) catch WiFi changes instead.
        ConnectionMonitor.unregister(getApplication<Application>().applicationContext)
        super.onCleared()
    }

    /** Manual Check Now — the only check that happens in BACKGROUND OFF mode. */
    fun refreshNow() {
        val info = BatteryManagerHelper.readCurrent(getApplication())
        if (info != null) {
            _battery.value = info
            updateEstimate(info)
            BatteryWidgetProvider.updateAll(getApplication(), info)
            viewModelScope.launch {
                ChargeSessionTracker.onReading(getApplication(), info)
            }
        }
        _notificationPermission.value =
            NotificationHelper.hasPermission(getApplication())
        // Permission states are re-checked every time the app comes back
        // to the foreground — so returning from a system settings page
        // shows ✓ on the Setup checklist right away.
        _batteryOptimizationExempt.value =
            PermissionChecker.isIgnoringBatteryOptimizations(getApplication())
        _fullScreenIntentAllowed.value =
            PermissionChecker.canUseFullScreenIntent(getApplication())
        _overlayGranted.value =
            PermissionChecker.canDrawOverlays(getApplication())
        _canInstallUnknownApps.value =
            PermissionChecker.canInstallUnknownApps(getApplication())
        _alarmPlaying.value = AlarmManagerHelper.isPlaying
        // Re-read the admin kill switch every time the app comes back
        // to the foreground.
        checkRemoteStatus()
    }

    /**
     * "এখনই চেক করো" button — the manual check, and the ONLY way a
     * threshold ever fires in BACKGROUND OFF mode.
     *
     * refreshNow() alone only refreshed the display: it never fed
     * the reading to the engine, so in BACKGROUND OFF mode tapping
     * the button at 100% showed 100% and rang nothing — the mode's
     * whole promise ("বন্ধ — শুধু এখনই চেক করো") was broken. This
     * feeds the fresh reading to the engine as a manual check: the
     * mode gate is bypassed, but the fully-stopped flag, the remote
     * kill switch, and the once-per-cycle fired set still apply,
     * and no automatic 5-minute reminder chain starts from it.
     * Kept separate from refreshNow() on purpose: onResume also
     * calls refreshNow(), and merely opening the app must not ring.
     */
    fun checkNow() {
        refreshNow()
        viewModelScope.launch {
            val info = BatteryManagerHelper.readCurrent(getApplication()) ?: return@launch
            BatteryAlertEngine.handleReading(getApplication(), info, manual = true)
        }
    }

    /**
     * Feeds one battery reading into the ETA sampler. Samples are kept
     * only while charging; unplugging (or a level drop) clears them so a
     * new charging session never inherits the old session's rate.
     * Samples are kept for an hour: the estimator normally uses the
     * last 30 minutes, and falls back to the full kept span when
     * charging is too slow for 1% in 30 minutes.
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
            chargeSamples.first().first < now - ChargingEstimator.RETENTION_MS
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
                // BACKGROUND OFF promises no automatic checks — the
                // 15-minute charging chain stops too.
                AlarmManagerHelper.cancelBatteryCheck(context)
            } else {
                // Use the new mode directly: settings.value is still
                // the old mode until DataStore re-emits.
                BatteryAlertEngine.scheduleBackupWork(context, settings.value.copy(mode = mode))
            }
        }
    }

    fun setBackupChecking(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBackupChecking(enabled)
            val context = getApplication<Application>().applicationContext
            if (enabled && settings.value.mode == OperatingMode.SMART_EVENT) {
                BatteryAlertEngine.scheduleBackupWork(
                    context,
                    settings.value.copy(backupChecking = enabled)
                )
            } else {
                BatteryAlertEngine.cancelBackupWork(context)
            }
        }
    }

    /**
     * "অ্যাপ সম্পূর্ণ বন্ধ" toggle (Part C, issue 10).
     *
     * ON (stopped = true): everything stops right now — any ringing
     * alarm (existing stop API), the 5-minute 100% reminder, ALL
     * WorkManager jobs, the WiFi NetworkCallback, and the foreground
     * Firebase live stream. The battery receiver, engine, and backup
     * worker all gate on the persisted flag too, so nothing can
     * re-fire from a battery event while stopped. The user's mode
     * (Smart Event / Background OFF) is NOT changed, so turning the
     * toggle back off resumes exactly the previous mode — and in
     * Smart Event Mode the backup worker + WiFi monitor are
     * re-scheduled / re-registered here.
     */
    fun setAppFullyStopped(stopped: Boolean) {
        viewModelScope.launch {
            val context = getApplication<Application>().applicationContext
            repository.setAppFullyStopped(stopped)
            if (stopped) {
                stopLiveStream()
                stopAlarm()
                AlarmManagerHelper.cancelFullReminder(context)
                AlarmManagerHelper.cancelBatteryCheck(context)
                WorkManager.getInstance(context).cancelAllWork()
                ConnectionMonitor.unregister(context)
            } else {
                val current = settings.value.copy(appFullyStopped = false)
                if (current.mode == OperatingMode.SMART_EVENT) {
                    BatteryAlertEngine.scheduleBackupWork(context, current)
                    ConnectionMonitor.register(context)
                }
                startLiveStream()
            }
        }
    }

    fun setThreshold(setting: ThresholdSetting) {
        viewModelScope.launch { repository.setThreshold(setting) }
    }

    fun setConnectionAlert(setting: ConnectionAlertSetting) {
        viewModelScope.launch { repository.setConnectionAlert(setting) }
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

    fun setOverheat(setting: OverheatSetting) {
        viewModelScope.launch { repository.setOverheat(setting) }
    }

    fun setVoiceAnnounce(enabled: Boolean) {
        viewModelScope.launch { repository.setVoiceAnnounce(enabled) }
    }

    fun setRepeatFullReminder(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRepeatFullReminder(enabled)
            if (!enabled) {
                AlarmManagerHelper.cancelFullReminder(getApplication())
            }
        }
    }

    fun testVoice() {
        VoiceAnnouncer.test(getApplication())
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearChargeHistory() }
    }

    /** Checks Firebase first, then menarul.cc.cd as fallback.
        Silent when up to date or offline. */
    fun checkForUpdate(manual: Boolean) {
        viewModelScope.launch {
            if (manual) _updateCheckStatus.value = "চেক করা হচ্ছে…"
            val remote = FirebaseControl.fetchRemoteUpdate()
            if (remote != null) {
                val installed = AppUpdater.installedVersionCode(getApplication())
                if (remote.versionCode > installed) {
                    _updateAvailable.value = remote
                    _updateCheckStatus.value = "নতুন ভার্সন পাওয়া গেছে: ${remote.versionName}"
                } else {
                    _updateCheckStatus.value = "তুমি লেটেস্ট ভার্সনে আছো"
                }
                return@launch
            }
            when (val result = AppUpdater.check(getApplication())) {
                is UpdateCheckResult.Available -> {
                    _updateAvailable.value = result.info
                    _updateCheckStatus.value = "নতুন ভার্সন পাওয়া গেছে: ${result.info.versionName}"
                }
                UpdateCheckResult.NoUpdate -> {
                    _updateCheckStatus.value = "তুমি লেটেস্ট ভার্সনে আছো"
                }
                UpdateCheckResult.CheckFailed -> {
                    // Offline: fall back to the last update the live
                    // stream or the backup worker cached (at most
                    // 15 minutes old), so the banner still shows —
                    // unless the user already dismissed this version.
                    val cached = repository.remoteUpdate.first()
                    val installed = AppUpdater.installedVersionCode(getApplication())
                    val dismissed = dismissedUpdateCode
                        ?: repository.dismissedUpdateCode.first()
                    if (cached != null && cached.versionCode > installed &&
                        cached.versionCode != dismissed
                    ) {
                        _updateAvailable.value = cached
                        _updateCheckStatus.value = "নতুন ভার্সন পাওয়া গেছে: ${cached.versionName}"
                    } else {
                        _updateCheckStatus.value = "চেক করা যায়নি — ইন্টারনেট দেখে আবার চেষ্টা করো"
                    }
                }
            }
        }
    }

    fun dismissUpdate() {
        val code = _updateAvailable.value?.versionCode
        dismissedUpdateCode = code
        _updateAvailable.value = null
        viewModelScope.launch { repository.setDismissedUpdateCode(code) }
    }

    /** Downloads the available update and opens the system install prompt. */
    fun downloadAndInstallUpdate() {
        val info = _updateAvailable.value ?: return
        viewModelScope.launch {
            val context = getApplication<Application>().applicationContext
            _updateDownloadState.value = UpdateDownloadState.Downloading
            if (!AppUpdater.canInstallUnknown(context)) {
                _updateDownloadState.value =
                    UpdateDownloadState.Failed("ইনস্টল অনুমতি নেই — সেটিংসে গিয়ে চালু করো")
                AppUpdater.openUnknownSourcesSettings(context)
                return@launch
            }
            val file = AppUpdater.downloadApk(context, info.apkUrl)
            if (file == null) {
                _updateDownloadState.value =
                    UpdateDownloadState.Failed("ডাউনলোড হয়নি — আবার চেষ্টা করো")
                return@launch
            }
            _updateDownloadState.value = UpdateDownloadState.Idle
            val opened = runCatching { AppUpdater.installApk(context, file) }.getOrDefault(false)
            if (!opened) {
                _updateDownloadState.value =
                    UpdateDownloadState.Failed("ইনস্টল খোলা যায়নি")
            }
        }
    }

    fun testNotification() {
        val context = getApplication<Application>().applicationContext
        if (!NotificationHelper.hasPermission(context)) return
        NotificationHelper.showBatteryNotification(
            context,
            "টেস্ট নোটিফিকেশন",
            "ব্যাটারি অ্যালার্ট কাজ করছে · ${toBengaliDigits(battery.value.levelPercent)}%"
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
            // Resetting must also stop everything that is running right
            // now — a ringing alarm, the 5-minute reminder, the WiFi
            // monitor, and the live stream — not just cancel the
            // backup work. (The stored settings themselves are reset
            // selectively in the repository: history, session, remote
            // cache, and setup flag survive.)
            stopAlarm()
            AlarmManagerHelper.cancelFullReminder(getApplication())
            AlarmManagerHelper.cancelBatteryCheck(getApplication())
            ConnectionMonitor.unregister(getApplication())
            stopLiveStream()
            repository.resetToDefaults()
            BatteryAlertEngine.cancelBackupWork(getApplication())
            // Reset clears the fully-stopped flag and restores Smart
            // Event Mode — the settings collector re-seeds the
            // 15-minute charging check chain if the phone is
            // charging, same pattern as the backup work above.
            // Reset also clears the fully-stopped flag, so the live
            // stream must come back too — otherwise kill-switch and
            // update changes stop arriving until the next foreground.
            // (Backup work + the WiFi monitor come back through the
            // settings collector in init.)
            if (!repository.settings.first().appFullyStopped) startLiveStream()
        }
    }
}
