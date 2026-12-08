package com.smartbattery.alert

import android.content.Context
import kotlinx.coroutines.flow.first

/** One finished charging session, for the history screen. */
data class ChargeSession(
    val startMs: Long,
    val startPercent: Int,
    val endMs: Long,
    val endPercent: Int
) {
    /** Minutes the charger was plugged in. */
    val durationMin: Long get() = ((endMs - startMs) / 60_000).coerceAtLeast(0)

    /** Percent gained during the session (negative if it fell). */
    val gain: Int get() = endPercent - startPercent
}

/**
 * Tracks charging sessions: a session starts when the charger is
 * plugged in and ends when it is unplugged. Sessions are stored in
 * DataStore (last 30 only) and shown on the history screen.
 *
 * Sessions are only recorded while the app's monitoring is alive
 * (Smart Event Mode, or the app open). If the app process is dead
 * when the charger is plugged in, that session has no start time and
 * is not recorded — the history is a record, not a guarantee.
 */
object ChargeSessionTracker {

    /** Last charging state seen in this process; null = not synced yet. */
    @Volatile
    private var lastCharging: Boolean? = null

    /**
     * Feed one battery reading in. Starts a session on the
     * not-charging -> charging transition, ends it on the reverse.
     * Safe to call from the ViewModel receiver and from the manifest
     * receiver (power connect/disconnect).
     */
    suspend fun onReading(context: Context, info: BatteryInfo) {
        // An unknown reading (-1%) must never open or close a session
        // — the history would get a "-1%" session.
        if (info.levelPercent < 0) return
        val appContext = context.applicationContext
        val repository = SettingsRepository(appContext)
        if (lastCharging == null) {
            // First reading in this process: sync with the stored
            // open session, if one was left open by a killed process.
            lastCharging = repository.hasOpenChargeSession()
        }
        val wasCharging = lastCharging ?: false
        if (info.isCharging && !wasCharging) {
            repository.startChargeSession(System.currentTimeMillis(), info.levelPercent)
            lastCharging = true
        } else if (!info.isCharging && wasCharging) {
            repository.endChargeSession(System.currentTimeMillis(), info.levelPercent)
            lastCharging = false
        }
    }
}
