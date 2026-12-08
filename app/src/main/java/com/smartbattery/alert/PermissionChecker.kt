package com.smartbattery.alert

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Permission status checks + the exact system screens for the onboarding
 * checklist (Setup screen). Everything here opens a system screen or a
 * system dialog — the app never grants anything to itself.
 *
 * Deliberately NOT here: Accessibility (most sensitive permission —
 * it can read everything on screen including passwords — and no
 * feature of this app needs it), and exact alarms (the app only uses
 * setAndAllowWhileIdle, so SCHEDULE_EXACT_ALARM is never needed).
 * No foreground service, autostart, or background keep-alive is asked
 * for either — the app stays event-driven and light on battery.
 */
object PermissionChecker {

    /** Notification runtime permission (Android 13+); older Android: always true. */
    fun hasNotificationPermission(context: Context): Boolean =
        NotificationHelper.hasPermission(context)

    /** True when the phone lets this app ignore battery optimizations. */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * True when the big lock-screen alarm may use a full-screen intent.
     * Below Android 14 there is no such switch — full-screen intent is
     * allowed by the USE_FULL_SCREEN_INTENT manifest permission alone.
     */
    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return manager.canUseFullScreenIntent()
    }

    /** True when Android lets this app install APKs ("install unknown apps"). */
    fun canInstallUnknownApps(context: Context): Boolean =
        AppUpdater.canInstallUnknown(context)

    /** Opens the system notification settings page for this app. */
    fun openNotificationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        }
    }

    /**
     * Asks the system to let this app ignore battery optimizations.
     * Opens the system dialog for THIS app; if the phone does not offer
     * it (some OEM builds), falls back to the optimization list page.
     * Needs the REQUEST_IGNORE_BATTERY_OPTIMIZATIONS manifest permission.
     */
    fun openIgnoreBatteryOptimizationRequest(context: Context) {
        val opened = runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    /**
     * Opens the "manage full-screen intent" page for this app (Android 14+).
     * Below Android 14 there is no such page — nothing to open.
     */
    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        }
    }

    /** Opens the "install unknown apps" page for this app. */
    fun openUnknownSourcesSettings(context: Context) {
        AppUpdater.openUnknownSourcesSettings(context)
    }

    /** Opens this app's own settings page (App info). */
    fun openAppDetails(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            context.startActivity(intent)
        }
    }
}
