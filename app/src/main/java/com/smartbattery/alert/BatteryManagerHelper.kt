package com.smartbattery.alert

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Snapshot of the battery state, read from the sticky ACTION_BATTERY_CHANGED intent. */
data class BatteryInfo(
    val levelPercent: Int,
    val isCharging: Boolean,
    val isFull: Boolean,
    val chargingType: ChargingType,
    val temperatureCelsius: Float,
    val voltageVolts: Float,
    val health: Int,
    /** Charging current in mA, if the device reports it; null otherwise. */
    val chargingCurrentMa: Int?
) {
    companion object {
        val UNKNOWN = BatteryInfo(
            levelPercent = -1,
            isCharging = false,
            isFull = false,
            chargingType = ChargingType.NONE,
            temperatureCelsius = Float.NaN,
            voltageVolts = Float.NaN,
            health = BatteryManager.BATTERY_HEALTH_UNKNOWN,
            chargingCurrentMa = null
        )
    }
}

enum class ChargingType { NONE, AC, USB, WIRELESS }

object BatteryManagerHelper {

    /** Reads the current battery state synchronously from the sticky broadcast. Returns null if unavailable. */
    fun readCurrent(context: Context): BatteryInfo? {
        val intent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ) ?: return null
        return fromIntent(intent, context)
    }

    /** Parses a battery intent (sticky ACTION_BATTERY_CHANGED or a delivered copy). */
    fun fromIntent(intent: Intent, context: Context? = null): BatteryInfo {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val chargingType = when {
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> ChargingType.AC
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> ChargingType.USB
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> ChargingType.WIRELESS
            else -> ChargingType.NONE
        }
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryInfo(
            levelPercent = percent,
            isCharging = isCharging,
            isFull = status == BatteryManager.BATTERY_STATUS_FULL || percent >= 100,
            chargingType = chargingType,
            temperatureCelsius = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                .takeIf { it != Int.MIN_VALUE }?.div(10f) ?: Float.NaN,
            voltageVolts = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, Int.MIN_VALUE)
                .takeIf { it != Int.MIN_VALUE }?.div(1000f) ?: Float.NaN,
            health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN),
            // The current is only a charging current while charging:
            // while discharging the same property is the discharge
            // current, which must never be shown as "charging current".
            chargingCurrentMa = if (isCharging) chargingCurrentMa(context) else null
        )
    }

    /**
     * Instantaneous charging current in mA, from BatteryManager.
     * The sign convention differs between devices (some report negative
     * while charging), so the absolute value is used — this is only ever
     * shown while charging. Returns null when the device does not report
     * a current (many phones do not).
     */
    fun chargingCurrentMa(context: Context?): Int? {
        if (context == null) return null
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val microAmps = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (microAmps == Int.MIN_VALUE || microAmps == 0) return null
        return kotlin.math.abs(microAmps) / 1000
    }

    fun chargingTypeLabel(type: ChargingType): String = when (type) {
        ChargingType.AC -> "AC"
        ChargingType.USB -> "USB"
        ChargingType.WIRELESS -> "ওয়্যারলেস"
        ChargingType.NONE -> "—"
    }

    /** Battery health in Bengali, for the dashboard stat card. */
    fun healthLabel(health: Int): String = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "ভালো"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "গরম"
        BatteryManager.BATTERY_HEALTH_DEAD -> "নষ্ট"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "ভোল্টেজ বেশি"
        BatteryManager.BATTERY_HEALTH_COLD -> "ঠান্ডা"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "ত্রুটি"
        else -> "—"
    }
}
