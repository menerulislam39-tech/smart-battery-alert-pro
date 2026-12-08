package com.smartbattery.admin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AdminStore(application.applicationContext)

    /** The saved Database secret, or null when none was entered yet. */
    val secret: StateFlow<String?> = store.secret
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** True once the stored secret has loaded (so the UI can tell
        "loading" apart from "no secret yet"). */
    private val _secretLoaded = MutableStateFlow(false)
    val secretLoaded: StateFlow<Boolean> = _secretLoaded

    private val _secretInput = MutableStateFlow("")
    val secretInput: StateFlow<String> = _secretInput

    private val _statusEnabled = MutableStateFlow(true)
    val statusEnabled: StateFlow<Boolean> = _statusEnabled

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage

    private val _updVersionCode = MutableStateFlow("")
    val updVersionCode: StateFlow<String> = _updVersionCode

    private val _updVersionName = MutableStateFlow("")
    val updVersionName: StateFlow<String> = _updVersionName

    private val _updApkUrl = MutableStateFlow("")
    val updApkUrl: StateFlow<String> = _updApkUrl

    private val _updNotes = MutableStateFlow("")
    val updNotes: StateFlow<String> = _updNotes

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    /** Last action result, in Bengali. */
    private val _result = MutableStateFlow<String?>(null)
    val result: StateFlow<String?> = _result

    /** Last values Firebase had (streamed or saved): the live stream
        only overwrites a field that still holds this value, so an
        edit the admin is typing right now is never clobbered. */
    @Volatile
    private var lastRemoteStatus: AdminRemoteStatus? = null
    @Volatile
    private var lastRemoteUpdate: AdminUpdateInfo? = null

    /** Live Firebase stream job: only while the Admin screen is open. */
    @Volatile
    private var streamJob: Job? = null

    /** Starts the live stream (SSE) with the given secret: values
        changed elsewhere arrive at once, no reopening, no polling.
        Safe to call twice — the old stream is cancelled first. Null
        secret = stop. Stopped by [stopLiveStream] when the screen
        closes or the secret is cleared. */
    fun startLiveStream(secretKey: String? = secret.value) {
        stopLiveStream()
        val key = secretKey ?: return
        streamJob = viewModelScope.launch(Dispatchers.IO) {
            AdminFirebase.streamControl(
                secret = key,
                onStatus = { status ->
                    val last = lastRemoteStatus
                    if (last == null ||
                        (_statusEnabled.value == last.enabled &&
                            _statusMessage.value == last.message)
                    ) {
                        _statusEnabled.value = status.enabled
                        _statusMessage.value = status.message
                    }
                    lastRemoteStatus = status
                },
                onUpdate = { update ->
                    val last = lastRemoteUpdate
                    if (last == null ||
                        (_updVersionCode.value == last.versionCode.toString() &&
                            _updVersionName.value == last.versionName &&
                            _updApkUrl.value == last.apkUrl &&
                            _updNotes.value == last.notes)
                    ) {
                        _updVersionCode.value = update.versionCode.toString()
                        _updVersionName.value = update.versionName
                        _updApkUrl.value = update.apkUrl
                        _updNotes.value = update.notes
                    }
                    lastRemoteUpdate = update
                },
                isActive = { streamJob?.isActive == true }
            )
        }
    }

    /** Stops the live stream (screen closed / app backgrounded). */
    fun stopLiveStream() {
        streamJob?.cancel()
        streamJob = null
    }

    override fun onCleared() {
        streamJob?.cancel()
        super.onCleared()
    }

    init {
        viewModelScope.launch {
            // When a secret appears (first save, or already saved), read
            // the current values from Firebase right away.
            var first = true
            store.secret.collect { value ->
                if (first) {
                    first = false
                    _secretLoaded.value = true
                }
                // Pass the value along: the stateIn StateFlow may not
                // have caught up yet when this collector runs.
                if (value != null) loadCurrent(value)
            }
        }
    }

    fun setSecretInput(value: String) {
        _secretInput.value = value
    }

    fun setStatusEnabled(value: Boolean) {
        _statusEnabled.value = value
    }

    fun setStatusMessage(value: String) {
        _statusMessage.value = value
    }

    fun setUpdVersionCode(value: String) {
        _updVersionCode.value = value.filter { it.isDigit() }
    }

    fun setUpdVersionName(value: String) {
        _updVersionName.value = value
    }

    fun setUpdApkUrl(value: String) {
        _updApkUrl.value = value
    }

    fun setUpdNotes(value: String) {
        _updNotes.value = value
    }

    /** Saves the typed secret on this phone, then reads the current values. */
    fun saveSecret() {
        val value = _secretInput.value.trim()
        if (value.isEmpty()) {
            _result.value = "সিক্রেট লেখো — খালি রাখা যাবে না"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            store.saveSecret(value)
            _secretInput.value = ""
            _result.value = "সিক্রেট সেভ হয়েছে"
            _busy.value = false
        }
    }

    /** Reads the current status + update from Firebase and fills the fields. */
    fun loadCurrent(key: String? = secret.value) {
        val secretKey = key ?: return
        viewModelScope.launch {
            _busy.value = true
            val status = AdminFirebase.fetchStatus(secretKey)
            val update = AdminFirebase.fetchUpdate(secretKey)
            if (status != null) {
                _statusEnabled.value = status.enabled
                _statusMessage.value = status.message
                lastRemoteStatus = status
            }
            if (update != null) {
                _updVersionCode.value = update.versionCode.toString()
                _updVersionName.value = update.versionName
                _updApkUrl.value = update.apkUrl
                _updNotes.value = update.notes
                lastRemoteUpdate = update
            }
            _result.value = when {
                status == null && update == null -> "পড়া যায়নি — সিক্রেট আর ইন্টারনেট দেখো"
                status == null || update == null -> "আংশিক পড়া গেছে — একটা নোড খালি থাকতে পারে"
                else -> "বর্তমান মান পড়া হয়েছে"
            }
            _busy.value = false
        }
    }

    /** Writes the status switch + message to Firebase. */
    fun saveStatus() {
        val key = secret.value ?: return
        viewModelScope.launch {
            _busy.value = true
            val ok = AdminFirebase.saveStatus(
                key,
                AdminRemoteStatus(_statusEnabled.value, _statusMessage.value)
            )
            if (ok) {
                lastRemoteStatus = AdminRemoteStatus(_statusEnabled.value, _statusMessage.value)
            }
            _result.value = if (ok) {
                if (_statusEnabled.value) "অ্যাপ চালু করা হয়েছে ✅" else "অ্যাপ বন্ধ করা হয়েছে ✅"
            } else {
                "সেভ হয়নি — সিক্রেট আর ইন্টারনেট দেখো"
            }
            _busy.value = false
        }
    }

    /** Writes the update info to Firebase. */
    fun saveUpdate() {
        val key = secret.value ?: return
        val code = _updVersionCode.value.toLongOrNull()
        if (code == null || code <= 0) {
            _result.value = "versionCode সংখ্যায় লেখো (যেমন 3)"
            return
        }
        if (_updApkUrl.value.isBlank()) {
            _result.value = "APK লিংক লেখো"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val ok = AdminFirebase.saveUpdate(
                key,
                AdminUpdateInfo(
                    versionCode = code,
                    versionName = _updVersionName.value.trim(),
                    apkUrl = _updApkUrl.value.trim(),
                    notes = _updNotes.value.trim()
                )
            )
            if (ok) {
                lastRemoteUpdate = AdminUpdateInfo(
                    versionCode = code,
                    versionName = _updVersionName.value.trim(),
                    apkUrl = _updApkUrl.value.trim(),
                    notes = _updNotes.value.trim()
                )
            }
            _result.value = if (ok) {
                "আপডেট সেভ হয়েছে ✅ — ইউজার অ্যাপ খুললেই জানবে"
            } else {
                "সেভ হয়নি — সিক্রেট আর ইন্টারনেট দেখো"
            }
            _busy.value = false
        }
    }

    /** Forgets the secret on this phone (back to the secret screen). */
    fun clearSecret() {
        viewModelScope.launch {
            store.clearSecret()
            _result.value = null
        }
    }
}
