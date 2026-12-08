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
 *
 * "Display over other apps" (SYSTEM_ALERT_WINDOW) IS here: the
 * full-screen alarm is the app's core feature, and on Android 14+
 * the full-screen-intent switch alone is not always enough — Xiaomi
 * HyperOS / MIUI in particular also wants the overlay switch on
 * before anything may appear over the lock screen. The manifest
 * must declare SYSTEM_ALERT_WINDOW, otherwise the system never even
 * offers the toggle for this app.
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

    /**
     * True when this app may draw over other apps ("Display over other
     * apps", SYSTEM_ALERT_WINDOW). Needs the SYSTEM_ALERT_WINDOW
     * manifest entry — without it the system never offers the toggle
     * and this always returns false.
     */
    fun canDrawOverlays(context: Context): Boolean =
        Settings.canDrawOverlays(context)

    /**
     * True on Xiaomi / Redmi / POCO phones running MIUI or HyperOS.
     * The manufacturer check covers Redmi devices; the system-property
     * check covers HyperOS builds where the manufacturer string may
     * differ. Reflection on android.os.SystemProperties is the only
     * way to read ro.miui.ui.version.name — there is no public API.
     */
    fun isMiui(): Boolean {
        if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) return true
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getter = clazz.getMethod("get", String::class.java)
            val raw = getter.invoke(null, "ro.miui.ui.version.name")
            val version = raw as? String
            version != null && version.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Opens MIUI / HyperOS's own per-app permission editor (the page
     * that lists "Show pop-up windows" / "পপ-আপ উইন্ডো দেখাও" under
     * Other permissions). Returns false when the phone does not offer
     * that page, so the caller can fall back to App info.
     *
     * Why this exists: on HyperOS the standard "Display over other
     * apps" toggle alone is not always enough — the MIUI-level
     * pop-up-window switch must ALSO be on before anything may appear
     * over the lock screen. A user who taps Allow on the standard
     * page and still sees no alarm is hitting this second switch.
     */
    fun openMiuiPermissionEditor(context: Context): Boolean {
        return runCatching {
            val intent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", context.packageName)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Opens the "Display over other apps" page for this app. The
     * standard Android page is primary; if the phone does not offer
     * it, the MIUI / HyperOS permission editor is tried next (it is
     * where HyperOS hides the extra "Show pop-up windows" switch),
     * and App info is the last fallback.
     */
    fun openOverlaySettings(context: Context) {
        val opened = runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!opened && !openMiuiPermissionEditor(context)) {
            openAppDetails(context)
        }
    }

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
