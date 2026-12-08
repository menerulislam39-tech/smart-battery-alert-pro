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

    /** Secret the current values were last loaded for. The auto-load
        in init runs once per secret — the manual "বর্তমান মান পড়ো"
        button and the post-save verification force a fresh read. */
    @Volatile
    private var lastLoadedSecret: String? = null

    /** Live Firebase stream job: only while the Admin screen is open. */
    @Volatile
    private var streamJob: Job? = null

    /** One Bengali sentence for a Firebase failure — wrong secret,
        offline, and other errors are told apart. */
    private fun failureMessage(failed: AdminResult.Failed): String = when (failed.failure) {
        AdminFailure.WRONG_SECRET ->
            "সিক্রেট ভুল — Firebase console → Project settings → Service accounts → " +
                "Database secrets থেকে সিক্রেট আবার কপি করে সেভ করো"
        AdminFailure.OFFLINE ->
            "ইন্টারনেট নেই — WiFi/ডেটা চালু করে আবার চেষ্টা করো"
        AdminFailure.HTTP_ERROR ->
            if (failed.httpCode != null) "Firebase থেকে পড়া যায়নি (HTTP ${failed.httpCode}) — পরে আবার চেষ্টা করো"
            else "Firebase-এ পৌঁছানো যায়নি — পরে আবার চেষ্টা করো"
    }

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
                isActive = { streamJob?.isActive == true },
                // Wrong secret: the stream already stopped itself
                // (no reconnect loop) — say so in plain Bengali.
                onAuthError = {
                    _result.value = "সিক্রেট ভুল — লাইভ আপডেট বন্ধ আছে। " +
                        "নতুন সিক্রেট দিয়ে আবার সেভ করো।"
                }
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
            // the current values from Firebase right away — once per
            // secret, so the post-save verification does not fetch twice.
            var first = true
            store.secret.collect { value ->
                if (first) {
                    first = false
                    _secretLoaded.value = true
                }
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

    /**
     * Saves the typed secret on this phone, then verifies it right
     * away with a real Firebase read: a wrong secret is reported at
     * once instead of failing silently later.
     */
    fun saveSecret() {
        // Copy-paste often brings a trailing newline, a space, or
        // surrounding quotes — none of those belong in the secret.
        val value = _secretInput.value.trim().trim('"', '\'')
        if (value.isEmpty()) {
            _result.value = "সিক্রেট লেখো — খালি রাখা যাবে না"
            return
        }
        if (value.any { it.isWhitespace() }) {
            _result.value = "সিক্রেটে ফাঁকা জায়গা থাকবে না — কপি করে আবার লেখো"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            try {
                store.saveSecret(value)
                _secretInput.value = ""
                _result.value = "সিক্রেট সেভ হয়েছে — যাচাই করা হচ্ছে…"
            } finally {
                _busy.value = false
            }
            // Verify now (forced read): the result tells whether the
            // secret actually works. The init collector skips its own
            // auto-load for this same secret.
            loadCurrent(value, force = true)
        }
    }

    /**
     * Reads the current status + update from Firebase and fills the
     * fields. The secret is read straight from DataStore — NOT from
     * the `secret` StateFlow, which can lag behind and used to make
     * this button silently do nothing. [force] = true for the manual
     * button and the post-save verification; the init auto-load runs
     * only once per secret.
     */
    fun loadCurrent(key: String? = null, force: Boolean = false) {
        viewModelScope.launch {
            val secretKey = key ?: store.getSecret()
            if (secretKey == null) {
                _result.value = "আগে Database secret সেভ করো"
                return@launch
            }
            if (!force && secretKey == lastLoadedSecret) return@launch
            lastLoadedSecret = secretKey
            _busy.value = true
            try {
                val status = AdminFirebase.fetchStatus(secretKey)
                val update = AdminFirebase.fetchUpdate(secretKey)
                val statusValue = (status as? AdminResult.Ok)?.value
                val updateValue = (update as? AdminResult.Ok)?.value
                if (statusValue != null) {
                    _statusEnabled.value = statusValue.enabled
                    _statusMessage.value = statusValue.message
                    lastRemoteStatus = statusValue
                }
                if (updateValue != null) {
                    _updVersionCode.value = updateValue.versionCode.toString()
                    _updVersionName.value = updateValue.versionName
                    _updApkUrl.value = updateValue.apkUrl
                    _updNotes.value = updateValue.notes
                    lastRemoteUpdate = updateValue
                }
                _result.value = when {
                    status is AdminResult.Failed -> failureMessage(status)
                    update is AdminResult.Failed -> failureMessage(update)
                    updateValue == null -> "স্ট্যাটাস পড়া হয়েছে — আপডেট এখনো দেওয়া হয়নি"
                    else -> "বর্তমান মান পড়া হয়েছে"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** Writes the status switch + message to Firebase. */
    fun saveStatus() {
        viewModelScope.launch {
            val key = store.getSecret()
            if (key == null) {
                _result.value = "আগে Database secret সেভ করো"
                return@launch
            }
            _busy.value = true
            try {
                val result = AdminFirebase.saveStatus(
                    key,
                    AdminRemoteStatus(_statusEnabled.value, _statusMessage.value)
                )
                if (result is AdminResult.Ok) {
                    lastRemoteStatus = AdminRemoteStatus(_statusEnabled.value, _statusMessage.value)
                    _result.value = if (_statusEnabled.value) "অ্যাপ চালু করা হয়েছে ✅" else "অ্যাপ বন্ধ করা হয়েছে ✅"
                } else {
                    _result.value = "সেভ হয়নি — " + failureMessage(result as AdminResult.Failed)
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** Writes the update info to Firebase. */
    fun saveUpdate() {
        val code = _updVersionCode.value.toLongOrNull()
        if (code == null || code <= 0) {
            _result.value = "versionCode সংখ্যায় লেখো (এখন ৪ চলছে — নতুন আপডেটের কোড ৫ বা বেশি হতে হবে)"
            return
        }
        if (_updApkUrl.value.isBlank()) {
            _result.value = "APK লিংক লেখো"
            return
        }
        viewModelScope.launch {
            val key = store.getSecret()
            if (key == null) {
                _result.value = "আগে Database secret সেভ করো"
                return@launch
            }
            _busy.value = true
            try {
                val info = AdminUpdateInfo(
                    versionCode = code,
                    versionName = _updVersionName.value.trim(),
                    apkUrl = _updApkUrl.value.trim(),
                    notes = _updNotes.value.trim()
                )
                val result = AdminFirebase.saveUpdate(key, info)
                if (result is AdminResult.Ok) {
                    lastRemoteUpdate = info
                    _result.value = "আপডেট সেভ হয়েছে ✅ — ইউজার অ্যাপ খুললেই জানবে"
                } else {
                    _result.value = "সেভ হয়নি — " + failureMessage(result as AdminResult.Failed)
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** Forgets the secret on this phone (back to the secret screen). */
    fun clearSecret() {
        viewModelScope.launch {
            stopLiveStream()
            lastLoadedSecret = null
            store.clearSecret()
            _result.value = null
        }
    }
}
