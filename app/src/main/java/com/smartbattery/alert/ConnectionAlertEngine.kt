package com.smartbattery.alert

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.first

/**
 * Fires the four connection alerts: charger connected, charger
 * disconnected, WiFi disconnected, and WiFi connected with real internet.
 *
 * Rules (same spirit as the battery thresholds):
 * - Only in SMART_EVENT mode (BACKGROUND OFF never fires automatically).
 * - "অ্যাপ সম্পূর্ণ বন্ধ" stops every alert here too.
 * - Each alert has its own Enabled / Notification / Alarm sound /
 *   Vibration switches in Settings ("Connection alerts").
 * - These alerts are notification + alarm sound + vibration, AND
 *   (code 9) the floating alarm window too: the connection
 *   notification's full-screen intent opens AlarmActivity with the
 *   same title/message/% when the full-screen path can fire; tapping
 *   the notification opens it otherwise. Before code 9 the tap
 *   opened the dashboard and the window never appeared for these
 *   alerts — that is why the user saw the message in no window.
 *
 * WiFi state is tracked as a transition: the last known state is stored
 * in DataStore, and an alert fires only when it actually changes. That
 * is what stops the "WiFi connected" alert from firing again every time
 * the app opens while WiFi was already connected.
 */
object ConnectionAlertEngine {

    /**
     * True only when the phone is on a WiFi network that Android has
     * verified to have real internet (NET_CAPABILITY_VALIDATED).
     * Merely being associated with a router is NOT enough — a router
     * with no internet, or a captive portal, does not count.
     * This only reads the connectivity state; it never sends anything
     * (the app's INTERNET permission is only for the in-app updater).
     */
    fun isWifiConnectedWithInternet(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Compares the current WiFi+internet state with the stored one and
     * fires the matching alert on a real change. Always stores the new
     * state, so a change that happens while alerts are off (e.g. in
     * BACKGROUND OFF mode) does not fire later when the mode is back on.
     * First ever check only stores the state, it never alerts.
     */
    suspend fun checkWifiTransition(context: Context, settings: AppSettings) {
        val appContext = context.applicationContext
        val repository = SettingsRepository(appContext)
        val current = isWifiConnectedWithInternet(appContext)
        val previous = repository.lastWifiState.first()
        repository.setLastWifiState(current)
        if (previous == null || previous == current) return
        if (settings.mode != OperatingMode.SMART_EVENT) return
        if (settings.appFullyStopped) return
        // Admin kill switch: the live NetworkCallback path has no other
        // gate, so WiFi alerts must check the cached remote state here.
        if (repository.remoteDisabled.first()) return
        if (current) fireWifiConnected(appContext, settings) else fireWifiDisconnected(appContext, settings)
    }

    /** Stores the current WiFi state without firing — baseline at monitor start. */
    suspend fun syncWifiBaseline(context: Context) {
        val appContext = context.applicationContext
        SettingsRepository(appContext).setLastWifiState(isWifiConnectedWithInternet(appContext))
    }

    /** Charger plugged in: "চার্জার লাগানো হয়েছে" + current %. */
    suspend fun fireChargerConnected(context: Context, settings: AppSettings, percent: Int) {
        val alert = settings.connectionAlertFor(ConnectionAlertSetting.CHARGER_CONNECTED) ?: return
        val percentBn = if (percent >= 0) toBengaliDigits(percent) else null
        val text = if (percentBn != null) {
            "ব্যাটারি $percentBn% — চার্জ হচ্ছে"
        } else {
            "চার্জার লাগানো হয়েছে"
        }
        fire(context, settings, alert, "চার্জার লাগানো হয়েছে", text, percent)
    }

    suspend fun fireChargerDisconnected(context: Context, settings: AppSettings, percent: Int) {
        val alert = settings.connectionAlertFor(ConnectionAlertSetting.CHARGER_DISCONNECTED) ?: return
        val percentBn = if (percent >= 0) toBengaliDigits(percent) else null
        val text = if (percentBn != null) {
            "ব্যাটারি $percentBn% ছিল — চার্জার খুলে গেছে"
        } else {
            "চার্জার খুলে গেছে"
        }
        fire(context, settings, alert, "চার্জ বন্ধ হয়ে গেছে", text, percent)
    }

    suspend fun fireWifiDisconnected(context: Context, settings: AppSettings) {
        val alert = settings.connectionAlertFor(ConnectionAlertSetting.WIFI_DISCONNECTED) ?: return
        fire(context, settings, alert, "WiFi বন্ধ হয়ে গেছে", "WiFi সংযোগ বিচ্ছিন্ন হয়েছে")
    }

    suspend fun fireWifiConnected(context: Context, settings: AppSettings) {
        val alert = settings.connectionAlertFor(ConnectionAlertSetting.WIFI_CONNECTED) ?: return
        fire(context, settings, alert, "WiFi কানেক্ট হয়েছে", "ইন্টারনেট পাওয়া গেছে")
    }

    private suspend fun fire(
        context: Context,
        settings: AppSettings,
        alert: ConnectionAlertSetting,
        title: String,
        text: String,
        /** Current battery % for the floating window's ring (-1 = unknown, shows "—"). */
        percent: Int = -1
    ) {
        if (settings.mode != OperatingMode.SMART_EVENT) return
        // "অ্যাপ সম্পূর্ণ বন্ধ" gate: no connection alert fires while
        // fully stopped — this also covers the WiFi NetworkCallback
        // path (ConnectionMonitor), which has no other gate.
        if (settings.appFullyStopped) return
        // Admin kill switch: charger alerts rely on the caller for
        // this, so the gate lives here as well — no alert fires while
        // the admin has the app off.
        if (SettingsRepository(context.applicationContext).remoteDisabled.first()) return
        if (!alert.enabled) return
        if (alert.notification && NotificationHelper.hasPermission(context)) {
            NotificationHelper.showBatteryNotification(context, title, text)
        }
        if (alert.vibration && settings.vibration) {
            AlarmManagerHelper.vibrateOnce(context)
        }
        if (alert.alarm && settings.alarmSound) {
            AlarmManagerHelper.startConnectionAlarmService(
                context, settings.alarmToneUri, title, text, percent
            )
        }
    }
}
