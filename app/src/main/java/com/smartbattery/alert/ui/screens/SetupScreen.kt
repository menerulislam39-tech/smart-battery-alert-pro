package com.smartbattery.alert.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.PermissionChecker
import com.smartbattery.alert.ShizukuHelper
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

/**
 * Advanced Setup + first-launch permission checklist.
 *
 * First launch opens this screen: every permission the app needs is one
 * checklist row — one Bengali line saying why, a live ✓ status, and a
 * button that opens the exact system page (or the system dialog). Coming
 * back from a settings page re-checks the status (MainActivity.onResume
 * → viewModel.refreshNow), so a granted permission shows ✓ right away.
 *
 * Each row also says IN BENGALI what to tap once the system page opens
 * ("পেজ খুললে: ...") — the page opening alone was not enough, users
 * did not know which switch/button to press there. And the first
 * still-missing row is marked "এখন এই ধাপটা করো" so there is always
 * exactly one obvious next step. A page that cannot open at all no
 * longer fails silently: PermissionChecker falls back (list page, then
 * App info) and shows a Bengali Toast saying what to do by hand.
 *
 * This screen is NOT first-launch-only: MainActivity shows it again on
 * every launch while any checklist permission is still missing (the
 * setupDone flag survives app updates, so a user who updated without
 * ever granting a permission would otherwise never see this list
 * again). The "ড্যাশবোর্ডে যাও" button always lets the user skip.
 *
 * Step 6 (Shizuku / root) is OPTIONAL and never blocks the launch:
 * with Shizuku or root the app can grant ITSELF the battery
 * exemption (one shell command), without the system page. Without
 * either, the app works exactly as before.
 *
 * The app stays event-driven and light on battery: it never runs in the
 * background, and this screen never asks for a foreground service,
 * autostart, or any keep-alive. Exact alarms are not used either (only
 * setAndAllowWhileIdle), and Accessibility is never requested — no
 * feature here needs it.
 */
@Composable
fun SetupScreen(
    notificationGranted: Boolean,
    batteryOptimizationExempt: Boolean,
    overlayGranted: Boolean,
    fullScreenIntentAllowed: Boolean,
    canInstallUnknownApps: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val fullScreenNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    // HyperOS / MIUI phones get a second, direct button on the overlay
    // row (see below): the standard page is not the whole story there.
    val isMiui = remember { PermissionChecker.isMiui() }
    // Auto-granted by Shizuku/root while this screen is open: the
    // battery row flips to ✓ right away instead of waiting for the
    // next onResume refresh (the grant is verified, not assumed).
    var batteryExemptOverride by remember { mutableStateOf(false) }
    val batteryExempt = batteryOptimizationExempt || batteryExemptOverride
    // The first still-missing row is THE next step — exactly one row
    // is highlighted at a time.
    val rowStates = listOf(
        notificationGranted,
        batteryExempt,
        overlayGranted,
        if (fullScreenNeeded) fullScreenIntentAllowed else true,
        canInstallUnknownApps
    )
    val nextIndex = rowStates.indexOfFirst { !it }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Advanced Setup", style = MaterialTheme.typography.titleLarge)
        Text(
            "Smart Event Mode listens for system battery events instead of " +
                "polling, so it uses almost no battery and never stays running " +
                "in the background. But Android may still restrict background " +
                "work — especially Xiaomi HyperOS / MIUI and Samsung. These steps " +
                "make delivery as reliable as Android allows.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text("অনুমতি চেকলিস্ট", style = MaterialTheme.typography.titleMedium)
        Text(
            "অ্যাপ ঠিকমতো কাজ করতে এই অনুমতিগুলো লাগবে। একটা একটা করে দাও — " +
                "বাটন চাপলেই ঠিক ওই সেটিংস পেজে যাবে। প্রতিটা ধাপের নিচে লেখা " +
                "আছে পেজ খুললে ঠিক কী চাপতে হবে। ফিরে এলে পাশে ✓ দেখাবে। " +
                "কোনোটা না দিলেও অ্যাপ চলবে, শুধু ওই কাজটা হবে না।",
            style = MaterialTheme.typography.bodyMedium
        )
        PermissionChecklistItem(
            title = "১. নোটিফিকেশন",
            why = "অ্যালার্ম আর সতর্কতা দেখাতে লাগবে — না দিলে কিছুই দেখতে পারবে না।",
            granted = notificationGranted,
            button = "অনুমতি দাও",
            doThis = "ডায়ালগে Allow / অনুমতি দাও চাপো",
            isNext = nextIndex == 0,
            onClick = onRequestNotificationPermission
        )
        PermissionChecklistItem(
            title = "২. ব্যাটারি অপটিমাইজেশন ছাড়",
            why = "চার্জিং অ্যালার্ট ঠিক সময়ে বাজতে দেবে; ফোন ব্যাকআপ চেক আটকে রাখবে না। " +
                "Recent থেকে অ্যাপ কাটলেও (swipe) অ্যালার্ম চলতে এটা চালু থাকতেই হবে।",
            granted = batteryExempt,
            button = "ছাড় দাও",
            doThis = "ডায়ালগে Allow চাপো; ডায়ালগ না এলে লিস্ট থেকে এই অ্যাপ " +
                "খুঁজে \"Don't optimize\" বাছো",
            isNext = nextIndex == 1,
            onClick = { PermissionChecker.openIgnoreBatteryOptimizationRequest(context) }
        )
        PermissionChecklistItem(
            title = "৩. অন্য অ্যাপের উপরে দেখাও",
            why = "লক স্ক্রিনের উপরে বড় \"চার্জ থেকে খুলো\" অ্যালার্ম স্ক্রিন দেখাতে লাগবে — " +
                "বিশেষ করে Xiaomi HyperOS / MIUI ফোনে এটা ছাড়া অ্যালার্ম স্ক্রিন আসে না।",
            granted = overlayGranted,
            button = "সেটিংস খুলো",
            doThis = "পেজে \"অন্য অ্যাপের উপরে দেখাও\" সুইচ ON করো",
            isNext = nextIndex == 2,
            onClick = { PermissionChecker.openOverlaySettings(context) },
            // HyperOS needs TWO switches on, not one: the standard
            // "Display over other apps" page AND the MIUI-level
            // "Show pop-up windows" (পপ-আপ উইন্ডো দেখাও) under App
            // info → Permissions → Other permissions. The second
            // button opens that MIUI page directly (deep link:
            // miui.intent.action.APP_PERM_EDITOR + extra_pkgname);
            // if it does not open, App info opens instead.
            extraHint = if (isMiui) {
                "HyperOS-এ দুটো সুইচই চালু লাগবে — উপরের পেজে " +
                    "\"অন্য অ্যাপের উপরে দেখাও\" আর নিচের বাটনের পেজে " +
                    "Permissions → Other permissions-এ \"পপ-আপ উইন্ডো দেখাও\"। " +
                    "দুটোর একটাও বন্ধ থাকলে লক স্ক্রিনে অ্যালার্ম আসবে না।"
            } else {
                null
            },
            extraButton = if (isMiui) "HyperOS পপ-আপ সেটিংস খুলো" else null,
            onExtraClick = {
                if (!PermissionChecker.openMiuiPermissionEditor(context)) {
                    PermissionChecker.openAppDetails(context)
                }
            }
        )
        PermissionChecklistItem(
            title = "৪. ফুল-স্ক্রিন নোটিফিকেশন (Android 14+)",
            why = "লক স্ক্রিনের উপরে বড় \"চার্জ থেকে খুলো\" স্ক্রিন দেখাতে লাগবে।",
            granted = fullScreenIntentAllowed,
            notNeeded = !fullScreenNeeded,
            button = if (fullScreenNeeded) "সেটিংস খুলো" else null,
            doThis = if (fullScreenNeeded) "পেজে সুইচ ON করো" else null,
            isNext = nextIndex == 3,
            onClick = { PermissionChecker.openFullScreenIntentSettings(context) }
        )
        PermissionChecklistItem(
            title = "৫. অজানা অ্যাপ ইনস্টল",
            why = "অ্যাপের ভেতর থেকে আপডেট ইনস্টল করতে লাগবে।",
            granted = canInstallUnknownApps,
            button = "সেটিংস খুলো",
            doThis = "পেজে \"এই উৎস থেকে অনুমতি দাও\" ON করো",
            isNext = nextIndex == 4,
            onClick = { PermissionChecker.openUnknownSourcesSettings(context) }
        )
        ShizukuStep(
            batteryExempt = batteryExempt,
            onAutoGranted = { batteryExemptOverride = true }
        )
        Text("আরও ভালো করতে (ঐচ্ছিক)", style = MaterialTheme.typography.titleMedium)
        SetupStep(
            title = "Xiaomi HyperOS / MIUI — ব্যাকগ্রাউন্ড থেকে কাটলেও যেন চলে",
            body = "HyperOS-এ Recent থেকে অ্যাপ কেটে (swipe) দিলে বা Security " +
                "ক্লিনার চালালে অ্যাপ force-stop-এর মতো বন্ধ হয়ে যায় — " +
                "তখন অ্যালার্ম, ব্যাকআপ চেক, কিছুই চলবে না যতক্ষণ না আবার " +
                "খুলছো। এটা ঠেকাতে তিনটে জিনিস করো: (১) নিচের বাটনে " +
                "Autostart চালু করো, (২) অ্যাপ সেটিংসে Battery saver → " +
                "No restrictions বাছো, (৩) Recent-এ অ্যাপের কার্ডে lock " +
                "(তালা) আইকন চাপো। এই অ্যাপ ব্যাকগ্রাউন্ডে চালু থাকে না — " +
                "ব্যাটারি ইভেন্ট এলেই জাগে, তাই চার্জ প্রায় খায় না।",
            button = if (isMiui) "Autostart পেজ খুলো" else "অ্যাপ সেটিংস খুলো",
            onClick = {
                if (isMiui) PermissionChecker.openMiuiAutoStart(context)
                else PermissionChecker.openAppDetails(context)
            }
        )
        SetupStep(
            title = "Samsung",
            body = "এই অ্যাপ ব্যাকগ্রাউন্ডে চালু থাকে না — ইভেন্ট এলেই জাগে। Battery " +
                "সেটিংসে অ্যাপটা Deep sleeping apps-এ থাকলে অ্যালার্ম দেরি হতে " +
                "পারে; এটা ফোনের নিজের নিয়ম — অ্যাপ জোর করে চালু থাকবে না।",
            button = "অ্যাপ সেটিংস খুলো",
            onClick = { PermissionChecker.openAppDetails(context) }
        )
        SetupStep(
            title = "সিস্টেম ব্যাটারি সেটিংস",
            body = "ফোন ঘণ্টার পর ঘণ্টা ফেলে রাখার পর অ্যালার্ট দেরিতে আসলে ফোনের " +
                "নিজের ব্যাটারি সেটিংস দেখো (Doze mode)।",
            button = "ব্যাটারি সেটিংস খুলো",
            onClick = {
                context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            }
        )
        Text(
            "Shizuku / রুট শুধু একটা কাজে ব্যবহার হয় — ব্যাটারি-অপটিমাইজেশন " +
                "ছাড় দেওয়া (cmd deviceidle whitelist)। সিস্টেম বদলানো হয় " +
                "না, কিছু ইনস্টল করা হয় না।",
            style = MaterialTheme.typography.labelMedium
        )
        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) { Text("ড্যাশবোর্ডে যাও") }
    }
}

/**
 * Step 6 — Shizuku / root (optional, advanced). NEVER blocks the
 * launch and never counts as a missing permission: without Shizuku
 * and without root the app works exactly as before, the user just
 * grants the battery exemption by hand in step 2.
 *
 * What it does: with Shizuku running (or root), ONE shell command
 * (`cmd deviceidle whitelist +<this app>`) grants the battery
 * exemption by itself, then verifies it with the same
 * isIgnoringBatteryOptimizations check step 2 uses — "অটো চালু
 * হয়েছে ✓" only shows when the exemption is really on. The root
 * access test (`su -c id`) runs only on a tap, never on its own,
 * because it can pop the Magisk prompt.
 */
@Composable
private fun ShizukuStep(
    batteryExempt: Boolean,
    onAutoGranted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var privState by remember { mutableStateOf<ShizukuHelper.PrivilegeState?>(null) }
    var privBusy by remember { mutableStateOf(false) }
    var privNote by remember { mutableStateOf<String?>(null) }

    fun refreshPriv() {
        scope.launch {
            privBusy = true
            privState = ShizukuHelper.snapshot(context)
            privBusy = false
        }
    }

    LaunchedEffect(Unit) {
        privBusy = true
        privState = ShizukuHelper.snapshot(context)
        privBusy = false
    }
    // The Shizuku Allow dialog answers through this listener — when
    // it comes back, re-read the state so the "অটো ছাড় দাও" button
    // appears without reopening the screen.
    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            privNote = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                "Shizuku অনুমতি পাওয়া গেছে ✓ — এখন \"অটো ছাড় দাও\" চাপো"
            } else {
                "Shizuku অনুমতি হয়নি — Shizuku অ্যাপে গিয়ে Allow করো"
            }
            refreshPriv()
        }
        ShizukuHelper.addPermissionListener(listener)
        onDispose { ShizukuHelper.removePermissionListener(listener) }
    }

    val shizukuText = when (privState?.shizuku) {
        null -> "যাচাই হচ্ছে…"
        ShizukuHelper.ShizukuState.GRANTED -> "Shizuku: চালু আছে ✓"
        ShizukuHelper.ShizukuState.NO_PERMISSION -> "Shizuku: অনুমতি হয়নি"
        ShizukuHelper.ShizukuState.NOT_RUNNING -> "Shizuku: চালু নেই (অ্যাপে Start দরকার)"
        ShizukuHelper.ShizukuState.NOT_INSTALLED -> "Shizuku: ইনস্টল নেই"
    }
    val rootText = when (privState?.root) {
        null -> "রুট: যাচাই হচ্ছে…"
        ShizukuHelper.RootState.GRANTED -> "রুট: আছে ✓"
        ShizukuHelper.RootState.PRESENT -> "রুট: আছে মনে হচ্ছে (পরীক্ষা করো)"
        ShizukuHelper.RootState.NO_ACCESS -> "রুট: অনুমতি হয়নি"
        ShizukuHelper.RootState.NOT_FOUND -> "রুট: নেই"
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("৬. Shizuku / রুট (ঐচ্ছিক — উন্নত)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Shizuku চালু থাকলে বা রুট থাকলে অ্যাপ নিজে ব্যাটারি ছাড় " +
                "দিতে পারবে — ২ নম্বর ধাপে সিস্টেম পেজে গিয়ে হাতে করতে " +
                "হবে না। Shizuku-ও নেই রুট-ও নেই: Shizuku ইনস্টল করলে " +
                "বা রুট থাকলে অ্যাপ নিজে পারমিশন নিতে পারবে। না থাকলেও " +
                "অ্যাপ চলবে।",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(shizukuText, style = MaterialTheme.typography.bodyMedium)
        Text(rootText, style = MaterialTheme.typography.bodyMedium)
        if (privNote != null) {
            Text(
                privNote!!,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (privBusy) {
            Text("কাজ চলছে…", style = MaterialTheme.typography.bodyMedium)
        }
        val shizuku = privState?.shizuku
        val root = privState?.root
        // Shizuku installed but not allowed yet → ask for it.
        if (shizuku == ShizukuHelper.ShizukuState.NO_PERMISSION && !privBusy) {
            OutlinedButton(
                onClick = {
                    if (!ShizukuHelper.requestShizukuPermission()) {
                        privNote = "Shizuku চালু নেই — Shizuku অ্যাপ খুলে Start করো"
                        refreshPriv()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("Shizuku অনুমতি চাও") }
        }
        // Shizuku installed but its server is not running → open it.
        if (shizuku == ShizukuHelper.ShizukuState.NOT_RUNNING && !privBusy) {
            OutlinedButton(
                onClick = {
                    if (!ShizukuHelper.openShizukuApp(context)) {
                        privNote = "Shizuku অ্যাপ খুলছে না — নিজে খুলে Start করো"
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("Shizuku অ্যাপ খুলো") }
            Text(
                "Shizuku অ্যাপে Start চাপো (ওয়্যারলেস ডিবাগিং বা রুট দিয়ে), তারপর এখানে ফিরে এসো।",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        // su binary exists but access untested → test it (may pop the
        // Magisk prompt — only on this tap, never on its own).
        if (root == ShizukuHelper.RootState.PRESENT && !privBusy) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        privBusy = true
                        val ok = ShizukuHelper.testRootAccess()
                        privNote = if (ok) {
                            "রুট আছে ✓ — এখন \"অটো ছাড় দাও\" চাপো"
                        } else {
                            "রুট অনুমতি হয়নি"
                        }
                        privState = ShizukuHelper.snapshot(context)
                        privBusy = false
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("রুট পরীক্ষা করো") }
        }
        // Privilege available → the one-tap auto grant.
        val canAuto = shizuku == ShizukuHelper.ShizukuState.GRANTED ||
            root == ShizukuHelper.RootState.GRANTED
        if (canAuto && !privBusy) {
            if (batteryExempt) {
                Text(
                    "ব্যাটারি ছাড় আগেই চালু আছে ✓",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            privBusy = true
                            val ok = ShizukuHelper.grantBatteryExemption(context)
                            if (ok) {
                                onAutoGranted()
                                privNote = "অটো চালু হয়েছে ✓ — ব্যাটারি-অপটিমাইজেশন ছাড় দেওয়া হয়েছে"
                            } else {
                                privNote = "হয়নি — ২ নম্বর ধাপ থেকে সিস্টেম পেজে গিয়ে করো"
                            }
                            privState = ShizukuHelper.snapshot(context)
                            privBusy = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) { Text("অটো ছাড় দাও") }
            }
        }
        // Neither Shizuku nor root → offer to install Shizuku.
        if (shizuku == ShizukuHelper.ShizukuState.NOT_INSTALLED &&
            root == ShizukuHelper.RootState.NOT_FOUND && !privBusy
        ) {
            OutlinedButton(
                onClick = { ShizukuHelper.openShizukuPlayStore(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("Shizuku ইনস্টল করো") }
        }
    }
}

/** One checklist row: why (Bengali), live ✓ status, what to tap on the
 * system page ("পেজ খুললে: ..."), and the button that opens the exact
 * system page.
 *
 * "attempted" is remembered per row: once the user has tapped the
 * button and come back from the settings page, a still-missing
 * permission no longer shows the plain "এখনো দেওয়া হয়নি" — it shows
 * "চালু হয়নি — আবার চেষ্টা করো" and the button becomes "আবার চেষ্টা
 * করো". The status itself is re-read from the system on every
 * onResume (MainActivity → viewModel.refreshNow), so this message
 * only appears when the real granted state is still false.
 *
 * "isNext" marks the first still-missing row — "এখন এই ধাপটা করো" —
 * so there is always exactly one obvious next step.
 */
@Composable
private fun PermissionChecklistItem(
    title: String,
    why: String,
    granted: Boolean,
    notNeeded: Boolean = false,
    button: String?,
    doThis: String? = null,
    isNext: Boolean = false,
    onClick: () -> Unit,
    extraHint: String? = null,
    extraButton: String? = null,
    onExtraClick: (() -> Unit)? = null
) {
    var attempted by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (isNext && !granted && !notNeeded) {
            Text(
                "এখন এই ধাপটা করো",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(why, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = when {
                notNeeded -> "✓ এই ফোনে দরকার নেই"
                granted -> "✓ দেওয়া হয়েছে"
                attempted -> "চালু হয়নি — আবার চেষ্টা করো"
                else -> "এখনো দেওয়া হয়নি"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (granted || notNeeded) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error
        )
        if (!granted && !notNeeded && doThis != null) {
            Text(
                "পেজ খুললে: $doThis",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (!granted && !notNeeded && extraHint != null) {
            Text(
                extraHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (button != null && !granted && !notNeeded) {
            OutlinedButton(
                onClick = { attempted = true; onClick() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(if (attempted) "আবার চেষ্টা করো" else button)
            }
        }
        if (extraButton != null && onExtraClick != null && !granted && !notNeeded) {
            OutlinedButton(
                onClick = { attempted = true; onExtraClick() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(extraButton)
            }
        }
    }
}

@Composable
private fun SetupStep(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) { Text(button) }
    }
}
