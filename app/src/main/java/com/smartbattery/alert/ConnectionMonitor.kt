package com.smartbattery.alert

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Listens for WiFi connect/disconnect while Smart Event Mode monitoring
 * is on, using ConnectivityManager.NetworkCallback.
 *
 * - The callback is registered only for WiFi transport, so mobile-data
 *   changes never trigger it.
 * - On registration the current WiFi state is stored as a baseline
 *   WITHOUT alerting, so opening the app while already on WiFi does
 *   not fire a spurious "WiFi connected" alert.
 * - Every event just asks [ConnectionAlertEngine] to compare the live
 *   state with the stored one — the engine decides whether anything
 *   really changed, and only then fires.
 *
 * Limit, stated honestly: this callback lives only while the app
 * process is alive. If Android kills the app, WiFi changes are caught
 * late by the 15-minute backup check instead (see BatteryBackupWorker).
 * A manifest receiver cannot do this job — Android stopped delivering
 * connectivity broadcasts to manifest receivers years ago.
 */
object ConnectionMonitor {

    private val scope = CoroutineScope(Dispatchers.Default)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun isRegistered(): Boolean = callback != null

    fun register(context: Context) {
        val appContext = context.applicationContext
        if (callback != null) return
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handleEvent(appContext)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // Fires when validation completes — this is what tells
                // "router connected" apart from "internet really works".
                handleEvent(appContext)
            }

            override fun onLost(network: Network) {
                handleEvent(appContext)
            }
        }
        // Baseline first: store the current state without alerting, so
        // the immediate callbacks for an already-connected WiFi stay silent.
        // Claim the slot before the coroutine runs, so a second register()
        // call cannot register the same callback twice.
        callback = cb
        scope.launch {
            runCatching { ConnectionAlertEngine.syncWifiBaseline(appContext) }
            // unregister() may have run while the baseline was syncing:
            // if the slot no longer holds this callback, do not register
            // it — otherwise it would leak and fire forever.
            if (callback !== cb) return@launch
            try {
                manager.registerNetworkCallback(request, cb)
            } catch (_: Exception) {
                // Registration can fail on restricted devices — WiFi
                // alerts then fall back to the 15-minute backup check.
                callback = null
            }
        }
    }

    fun unregister(context: Context) {
        val cb = callback ?: return
        callback = null
        runCatching {
            val manager = context.applicationContext
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            manager.unregisterNetworkCallback(cb)
        }
    }

    private fun handleEvent(context: Context) {
        scope.launch {
            runCatching {
                val repository = SettingsRepository(context.applicationContext)
                val settings = repository.settings.first()
                ConnectionAlertEngine.checkWifiTransition(context.applicationContext, settings)
            }
        }
    }
}
