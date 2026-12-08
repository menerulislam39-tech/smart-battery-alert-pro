package com.smartbattery.alert

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

/**
 * Permission status checks + the exact system screens for the onboarding
 * checklist (Setup screen). Everything here opens a system screen or a
 * system dialog — the app never grants anything to itself.
 *
 * Every open* function VERIFIES before it opens: startActivity-র আগে
 * resolveActivity দিয়ে দেখা হয় ওই পেজের handler আদৌ আছে কিনা —
 * HyperOS-এ কিছু intent-এর handler থাকে না, আর handler ছাড়া
 * startActivity হয় crash করে নয়তো নীরবে কিছুই করে না। না খুললে
 * পরের fallback চেষ্টা হয়; App info খুললে সেটাই সাফল্য ধরা হয় —
 * "পেজ খুলছে না" Toast আসে শুধু যখন কিছুই খোলে না (কোড ৯: আগে
 * Toast দেখিয়ে তারপর App info খুলত, তাই খোলা পেজের উপরেও failure
 * Toast দেখাত)। runCatching কখনো নীরবে গিলে ফেলে না — প্রতিটা
 * ব্যর্থতার একটা দৃশ্যমান পরিণতি থাকে.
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
     * Tries to open one system page. Returns true only when the page
     * actually opened. resolveActivity checks the handler BEFORE
     * startActivity; ActivityNotFoundException / SecurityException are
     * still caught because the check can lie (race, OEM quirks).
     * Callers pass an Activity context (Setup screen) — AppUpdater
     * adds FLAG_ACTIVITY_NEW_TASK itself for its application context.
     */
    fun openPage(context: Context, intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(context.packageManager) == null) return false
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /** Shown only when NO system page could be opened at all — not
     * when a fallback page opened. The old code toasted this and THEN
     * opened App info, so the user saw a failure Toast on top of a
     * working page (screenshot proof, code 9). */
    private fun toastPageFailed(context: Context) {
        toast(context, "পেজ খুলছে না — সেটিংস থেকে হাতে করো")
    }

    private fun toast(context: Context, text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    /**
     * Fallback helper for every open* function: try the primary page;
     * if it does not open, try App info. Returns true when ANY page
     * opened — App info opening counts as SUCCESS, not failure. The
     * failure Toast appears only when nothing opened at all.
     */
    private fun openOrAppDetails(context: Context, primary: () -> Boolean): Boolean {
        if (primary()) return true
        if (tryAppDetails(context)) return true
        toastPageFailed(context)
        return false
    }

    /**
     * One-line device label for the Setup screen, e.g. "HyperOS 4 ·
     * Android 17" or "Android 15". The HyperOS/MIUI version comes
     * from ro.miui.ui.version.name (e.g. "V14") or
     * ro.mi.os.version.name where HyperOS reports it; empty when
     * neither property exists (non-Xiaomi phones). Never throws.
     */
    fun deviceLabel(): String {
        val miuiVersion = readSystemProperty("ro.miui.ui.version.name")
            ?: readSystemProperty("ro.mi.os.version.name")
        val android = "Android ${Build.VERSION.RELEASE}"
        return if (miuiVersion.isNullOrBlank()) android
        else "HyperOS/MIUI $miuiVersion · $android"
    }

    private fun readSystemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getter = clazz.getMethod("get", String::class.java)
            (getter.invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Opens MIUI / HyperOS Autostart for this app (Security app →
     * Autostart). Needed because on HyperOS swiping the app out of
     * Recents (or "Clear all" / the Security cleaner) behaves like a
     * force-stop: manifest receivers, WorkManager and alarms all stop
     * until the app is opened again. Autostart ON lets the app start
     * itself again after being killed or rebooted.
     *
     * There is NO public API to read autostart state, so this is a
     * "walk the user to the page" step, not a ✓/✗ checklist row.
     * Action first (the autostart screen answers to
     * miui.intent.action.OP_AUTO_START — an action survives HyperOS
     * renames of the activity class), explicit component second,
     * App info last.
     */
    fun openMiuiAutoStart(context: Context): Boolean {
        // Code 9: App info opening counts as success — the failure
        // Toast appears only when even App info does not open.
        return openOrAppDetails(context) {
            val byAction = Intent("miui.intent.action.OP_AUTO_START")
            if (openPage(context, byAction)) return@openOrAppDetails true
            val byComponent = Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            }
            openPage(context, byComponent)
        }
    }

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
        val intent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", context.packageName)
        }
        return openPage(context, intent)
    }

    /**
     * Opens the "Display over other apps" page for this app. The
     * standard Android page is primary; if the phone does not offer
     * it, the MIUI / HyperOS permission editor is tried next (it is
     * where HyperOS hides the extra "Show pop-up windows" switch),
     * and App info is the last fallback.
     */
    fun openOverlaySettings(context: Context): Boolean {
        // Code 9: App info opening counts as success — the old code
        // toasted "পেজ খুলছে না" and then opened App info anyway.
        return openOrAppDetails(context) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            if (openPage(context, intent)) return@openOrAppDetails true
            openMiuiPermissionEditor(context)
        }
    }

    /** Opens the system notification settings page for this app. */
    fun openNotificationSettings(context: Context): Boolean {
        return openOrAppDetails(context) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            openPage(context, intent)
        }
    }

    /**
     * Asks the system to let this app ignore battery optimizations.
     * Opens the system dialog for THIS app; if the phone does not offer
     * it (some OEM builds), falls back to the optimization list page.
     * Needs the REQUEST_IGNORE_BATTERY_OPTIMIZATIONS manifest permission.
     *
     * Kept for compatibility — the Setup screen's battery row now uses
     * [openBatteryDetailSettings], which puts the per-app detail page
     * (App info → Battery saver → No restrictions) ahead of the list.
     */
    fun openIgnoreBatteryOptimizationRequest(context: Context): Boolean {
        // 1) System dialog for THIS app — this is the page the user
        // reported never opens (on some HyperOS builds the intent has
        // no handler at all, so the old silent runCatching just did
        // nothing). Verified with resolveActivity first.
        val dialog = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        if (openPage(context, dialog)) return true
        // 2) The optimization list page, with a spoken instruction:
        // the user must find this app in the list and pick
        // "Don't optimize" for it.
        if (openPage(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            Toast.makeText(
                context,
                "লিস্ট থেকে এই অ্যাপ খুঁজে \"Don't optimize\" বাছো",
                Toast.LENGTH_LONG
            ).show()
            return true
        }
        // 3) Last resort: App info (counts as success — the failure
        // Toast appears only when even that does not open).
        if (tryAppDetails(context)) return true
        toastPageFailed(context)
        return false
    }

    /**
     * Opens the per-app BATTERY detail page for this app — the page
     * where the user picks Battery saver → No restrictions — with the
     * standard exemption dialog first. Chain, each step verified with
     * resolveActivity (the [openPage] pattern) before it is tried:
     *
     * 1) The system exemption dialog for THIS app
     *    (ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS). On HyperOS
     *    this dialog sometimes has no handler at all, so a failure
     *    here is normal, not an error.
     * 2) The MIUI PowerKeeper per-app detail page (direct deep link,
     *    resolveActivity-verified; silently skipped when this
     *    HyperOS build does not offer it).
     * 3) The per-app detail page (App info,
     *    ACTION_APPLICATION_DETAILS_SETTINGS + package URI). On
     *    HyperOS / MIUI this IS the battery detail page: it shows
     *    "Battery saver" right on it, and Battery saver → No
     *    restrictions is the MIUI-level switch the alarm needs
     *    (separate from the standard exemption in step 1).
     * 4) The optimization list page
     *    (ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), with a Toast
     *    telling the user to find this app in the list.
     *
     * The failure Toast appears only when NOTHING opened at all —
     * App info opening counts as success (code 9: the old code
     * toasted "পেজ খুলছে না" and then opened App info anyway, so
     * the user saw a failure Toast on top of a working page).
     */
    fun openBatteryDetailSettings(context: Context): Boolean {
        // 1) System dialog for THIS app.
        val dialog = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        if (openPage(context, dialog)) return true
        // 2) MIUI PowerKeeper per-app detail page (direct deep link —
        // the page where "No restrictions" is picked). Two attempts
        // inside openPowerKeeperDetail (HoldApplicationsDetailActivity,
        // then HIDDEN_APPS_CONFIG_ACTIVITY), each resolveActivity
        // verified; silently skipped when this HyperOS build does not
        // offer either (the component names vary across releases —
        // verified 2026-12-08: neither is proven to work on HyperOS 4,
        // so App info below is the reliable page).
        if (openPowerKeeperDetail(context)) return true
        // 3) Per-app detail page (App info) — Battery saver lives here.
        if (tryAppDetails(context)) return true
        // 4) The optimization list page, with a spoken instruction.
        if (openPage(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
            Toast.makeText(
                context,
                "লিস্ট থেকে এই অ্যাপ খুঁজে \"Don't optimize\" বাছো",
                Toast.LENGTH_LONG
            ).show()
            return true
        }
        // Last resort: Toast only when NOTHING opened at all.
        toastPageFailed(context)
        return false
    }

    /**
     * Tries the MIUI PowerKeeper per-app battery detail page directly
     * (the "No restrictions" screen for this app). Best-effort deep
     * link, tried in order — each step resolveActivity-verified,
     * silently skipped when this HyperOS build does not offer it:
     *
     * 1) HoldApplicationsDetailActivity (com.miui.powerkeeper) with
     *    "package_name" + "package_label" extras — the only evidence
     *    for it is a 2026 ShizukuPlus commit that tries it first and
     *    falls back; NO test report confirms it works on HyperOS 3/4.
     * 2) The old MIUI action
     *    miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY with the same
     *    extras — verified for old MIUI, unproven on HyperOS 4.
     * 3) Nothing else direct exists: HyperOS's real detail screen
     *    (PowerDetailActivity in com.miui.securitycenter) has no
     *    public launch intent/component found anywhere — so the
     *    chain falls through to App info, which on HyperOS IS the
     *    battery detail page (Battery saver → No restrictions).
     * Never toasts, never throws.
     */
    fun openPowerKeeperDetail(context: Context): Boolean {
        val label = runCatching {
            context.applicationInfo.loadLabel(context.packageManager).toString()
        }.getOrNull() ?: context.packageName
        val byComponent = Intent().apply {
            component = ComponentName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HoldApplicationsDetailActivity"
            )
            putExtra("package_name", context.packageName)
            putExtra("package_label", label)
        }
        if (openPage(context, byComponent)) return true
        val byAction = Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY").apply {
            putExtra("package_name", context.packageName)
            putExtra("package_label", label)
        }
        return openPage(context, byAction)
    }

    /**
     * Opens the "manage full-screen intent" page for this app (Android 14+).
     * Below Android 14 there is no such page — nothing to open.
     */
    fun openFullScreenIntentSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        // Code 9: App info opening counts as success.
        return openOrAppDetails(context) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            openPage(context, intent)
        }
    }

    /** Opens the "install unknown apps" page for this app. */
    fun openUnknownSourcesSettings(context: Context): Boolean {
        // Code 9: App info opening counts as success.
        return openOrAppDetails(context) {
            AppUpdater.openUnknownSourcesSettings(context)
        }
    }

    /** Opens this app's own settings page (App info). */
    fun openAppDetails(context: Context): Boolean {
        if (tryAppDetails(context)) return true
        toastPageFailed(context)
        return false
    }

    /**
     * App info without the Toast — the quiet step inside fallback
     * chains ([openBatteryDetailSettings]) that toast only once, at
     * the very end, instead of once per failed step.
     */
    private fun tryAppDetails(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        return openPage(context, intent)
    }
}
