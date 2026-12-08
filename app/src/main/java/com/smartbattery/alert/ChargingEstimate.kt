package com.smartbattery.alert

import kotlin.math.ceil

/**
 * Charging time estimate, computed only from the phone's own recent
 * charging rate. No network, no extra permission.
 *
 * How the rate is found: the ViewModel keeps level samples (time + %)
 * while charging. The rate is the level gain over the last 10 minutes
 * (oldest vs newest sample in that window), so one jumpy reading cannot
 * swing the estimate. A rate only counts once the level has risen at
 * least 1% over at least 1 minute — before that the UI shows
 * "Calculating…" instead of a made-up number.
 *
 * The estimate is just that — an estimate. Charging slows down near
 * full and the charger/phone may throttle, so the real finish time can
 * move. The rate is re-computed on every new battery reading.
 */
sealed interface ChargingEstimate {
    /** Not charging (or already full): the estimate section is hidden. */
    data object NotCharging : ChargingEstimate

    /** Charging, but not enough samples yet to compute a rate. */
    data object Calculating : ChargingEstimate

    data class Ready(
        /** Percent gained per minute, from the last-10-minute window. */
        val ratePercentPerMin: Float,
        /** Minutes left until 100%. */
        val minutesToFull: Int,
        /** Local wall-clock time when 100% is expected (epoch millis). */
        val readyAtMillis: Long,
        /** Nearest enabled threshold above the current level, if any. */
        val nextThresholdPercent: Int?,
        /** Minutes left until that threshold, if it is below 100%. */
        val minutesToNextThreshold: Int?,
        /** Charging current in mA, if the device reports it. */
        val currentMa: Int?,
        /** Charging power in watts, if current and voltage are known. */
        val powerWatts: Float?
    ) : ChargingEstimate
}

object ChargingEstimator {

    /** Only samples inside this window count towards the rate. */
    const val WINDOW_MS = 10 * 60 * 1000L

    fun estimate(
        samples: List<Pair<Long, Int>>,
        levelPercent: Int,
        enabledThresholds: List<Int>,
        nowMs: Long,
        currentMa: Int?,
        voltageVolts: Float
    ): ChargingEstimate {
        val window = samples.filter { it.first >= nowMs - WINDOW_MS }
        if (window.size < 2) return ChargingEstimate.Calculating
        val oldest = window.first()
        val newest = window.last()
        val gain = newest.second - oldest.second
        val elapsedMin = (newest.first - oldest.first) / 60_000f
        if (gain < 1 || elapsedMin < 1f) return ChargingEstimate.Calculating

        val rate = gain / elapsedMin
        val minutesToFull = ceil((100 - levelPercent) / rate).toInt().coerceAtLeast(1)
        val next = enabledThresholds.filter { it > levelPercent }.minOrNull()
        val minutesToNext = if (next != null && next < 100) {
            ceil((next - levelPercent) / rate).toInt().coerceAtLeast(1)
        } else {
            null
        }
        val watts = if (currentMa != null && !voltageVolts.isNaN()) {
            currentMa / 1000f * voltageVolts
        } else {
            null
        }
        return ChargingEstimate.Ready(
            ratePercentPerMin = rate,
            minutesToFull = minutesToFull,
            readyAtMillis = nowMs + minutesToFull * 60_000L,
            nextThresholdPercent = next,
            minutesToNextThreshold = minutesToNext,
            currentMa = currentMa,
            powerWatts = watts
        )
    }
}
