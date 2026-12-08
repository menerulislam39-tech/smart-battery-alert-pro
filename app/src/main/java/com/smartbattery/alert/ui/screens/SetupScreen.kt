package com.smartbattery.alert.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.PermissionChecker
import com.smartbattery.alert.ShizukuHelper
import com.smartbattery.alert.ui.components.GlowCard
import com.smartbattery.alert.ui.components.GreenButton
import com.smartbattery.alert.ui.components.GreenOutlineButton
import com.smartbattery.alert.ui.components.ShieldCheckIcon
import com.smartbattery.alert.ui.theme.ElectricGreen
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
 * — not a small hint any more, but a big, primary-coloured box titled
 * "ওখানে গিয়ে করো:" ("পেজ খুললে: ..." is gone) — because the page
 * opening alone was not enough, users did not know which switch/button
 * to press there. Each instruction matches that step's real system
 * page (notification: Allow on the dialog; battery: App info →
 * Battery saver → No restrictions; overlay: the switch ON, plus the
 * HyperOS pop-up Allow; full-screen: the switch ON; install: "এই উৎস
 * থেকে অনুমতি দাও" ON). And the first still-missing row is marked
 * "এখন এই ধাপটা করো" so there is always exactly one obvious next step.
 * A page that cannot open at all no longer fails silently:
 * PermissionChecker falls back (list page, then App info) and shows a
 * Bengali Toast saying what to do by hand.
 *
 * Guided mode ("একে একে সব পারমিশন দাও"): one tap walks the user
 * through the five checklist steps in order — each system page opens
 * by itself, and coming back from a page (MainActivity.onResume →
 * viewModel.refreshNow re-reads the statuses) opens the next still-
 * missing one. It can never loop: it auto-opens only when (i) guided
 * is on, (ii) at least one page was already opened this session, and
 * (iii) the current first-missing step is different from the last
 * step it auto-opened. It stops when everything is done, when the
 * user taps "থামাও", or when "ড্যাশবোর্ডে যাও" is tapped. All guided
 * state lives in this screen (remember + LaunchedEffect); the Shizuku
 * step is NOT part of guided mode — it is optional and separate.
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
    // Guided mode state — all of it lives in this screen, nothing in
    // MainActivity or the ViewModel. See the LaunchedEffect below for
    // the loop guard.
    var guidedRunning by remember { mutableStateOf(false) }
    var guidedOpenedCount by remember { mutableStateOf(0) }
    var lastAutoOpenedIndex by remember { mutableStateOf<Int?>(null) }
    var guidedStatus by remember { mutableStateOf<String?>(null) }
    val stepNames = listOf(
        "নোটিফিকেশন",
        "ব্যাটারি অপটিমাইজেশন ছাড়",
        "অন্য অ্যাপের উপরে দেখাও",
        "ফুল-স্ক্রিন নোটিফিকেশন",
        "অজানা অ্যাপ ইনস্টল"
    )
    // One opener per checklist row, in the same order as rowStates —
    // the row buttons below and the guided flow both use this list, so
    // a tap and an auto-open always open the same page.
    val stepOpeners: List<() -> Unit> = listOf(
        { onRequestNotificationPermission() },
        { PermissionChecker.openBatteryDetailSettings(context) },
        { PermissionChecker.openOverlaySettings(context) },
        { PermissionChecker.openFullScreenIntentSettings(context) },
        { PermissionChecker.openUnknownSourcesSettings(context) }
    )
    fun openStep(index: Int) {
        guidedOpenedCount++
        guidedStatus = "এখন ${index + 1} নম্বর ধাপ খুলছে… — ${stepNames[index]}"
        stepOpeners[index]()
    }
    // Guided auto-open. Fires when guidedRunning flips on or when
    // nextIndex changes (a return from a settings page re-reads the
    // statuses via MainActivity.onResume → viewModel.refreshNow, so a
    // granted step moves nextIndex forward). Loop guard — auto-open
    // ONLY when all three hold:
    // (i) guided is on, (ii) at least one page was already opened
    // this session, (iii) the current first-missing step is different
    // from the last step this flow auto-opened. A user who comes back
    // WITHOUT granting leaves nextIndex == lastAutoOpenedIndex, so
    // nothing re-opens — no loop, no page spam. When nothing is left,
    // the flow stops itself.
    LaunchedEffect(guidedRunning, nextIndex) {
        if (!guidedRunning) return@LaunchedEffect
        if (nextIndex == -1) {
            guidedRunning = false
            guidedStatus = "সব ধাপ শেষ ✓ — ড্যাশবোর্ডে যাও"
            return@LaunchedEffect
        }
        if (guidedOpenedCount > 0 && lastAutoOpenedIndex != nextIndex) {
            lastAutoOpenedIndex = nextIndex
            openStep(nextIndex)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ShieldCheckIcon(modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("পারমিশন সেটআপ", style = MaterialTheme.typography.titleLarge)
        Text(
            "Smart Event Mode ব্যাটারি ইভেন্ট শুনে চলে — পোলিং করে না, তাই " +
                "চার্জ প্রায় খায় না আর ব্যাকগ্রাউন্ডে চালু থাকে না। কিন্তু " +
                "অ্যান্ড্রয়েড (বিশেষ করে HyperOS / MIUI) ব্যাকগ্রাউন্ড কাজ " +
                "আটকাতে পারে — এই ধাপগুলো অ্যালার্ম ঠিক সময়ে বাজতে দেয়।",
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
        // Guided mode: one tap walks through all five checklist steps
        // in order. The Shizuku step (below) is NOT part of this flow.
        GlowCard {
            Text("একে একে সব পারমিশন দাও", style = MaterialTheme.typography.titleMedium)
            Text(
                "একবার চালু করলে প্রতিটা ধাপের পেজ নিজে থেকে খুলবে — তুমি " +
                    "শুধু ওখানে গিয়ে বড় বাক্সে লেখা কাজটা করবে, তারপর ফিরে " +
                    "আসবে; পরের ধাপের পেজ নিজে খুলে যাবে।",
                style = MaterialTheme.typography.bodyMedium
            )
            if (guidedStatus != null) {
                Text(
                    guidedStatus!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (guidedRunning) {
                GreenButton(
                    text = "থামাও",
                    danger = true,
                    onClick = {
                        guidedRunning = false
                        guidedStatus = "থামানো হয়েছে — বাকি ধাপগুলো নিজে করো"
                    }
                )
            } else {
                GreenButton(
                    text = "একে একে সব পারমিশন দাও",
                    onClick = {
                        if (nextIndex == -1) {
                            guidedStatus = "সব ধাপ শেষ ✓ — ড্যাশবোর্ডে যাও"
                            return@GreenButton
                        }
                        guidedRunning = true
                        lastAutoOpenedIndex = nextIndex
                        openStep(nextIndex)
                    }
                )
            }
        }
        PermissionChecklistItem(
            title = "১. নোটিফিকেশন",
            why = "অ্যালার্ম আর সতর্কতা দেখাতে লাগবে — না দিলে কিছুই দেখতে পারবে না।",
            granted = notificationGranted,
            button = "অনুমতি দাও",
            doThis = "ডায়ালগে Allow / অনুমতি দাও চাপো",
            isNext = nextIndex == 0,
            onClick = { stepOpeners[0]() }
        )
        PermissionChecklistItem(
            title = "২. ব্যাটারি অপটিমাইজেশন ছাড়",
            why = "চার্জিং অ্যালার্ট ঠিক সময়ে বাজতে দেবে; ফোন ব্যাকআপ চেক আটকে রাখবে না। " +
                "Recent থেকে অ্যাপ কাটলেও (swipe) অ্যালার্ম চলতে এটা চালু থাকতেই হবে।",
            granted = batteryExempt,
            button = "ছাড় দাও",
            doThis = "App info খুলবে → Battery saver চাপো → No restrictions বাছো " +
                "(ডায়ালগ এলে Allow চাপো)",
            isNext = nextIndex == 1,
            onClick = { stepOpeners[1]() }
        )
        PermissionChecklistItem(
            title = "৩. অন্য অ্যাপের উপরে দেখাও",
            why = "লক স্ক্রিনের উপরে বড় \"চার্জ থেকে খুলো\" অ্যালার্ম স্ক্রিন দেখাতে লাগবে — " +
                "বিশেষ করে Xiaomi HyperOS / MIUI ফোনে এটা ছাড়া অ্যালার্ম স্ক্রিন আসে না।",
            granted = overlayGranted,
            button = "সেটিংস খুলো",
            doThis = "\"অন্য অ্যাপের উপরে দেখাও\" সুইচ ON করো — HyperOS পপ-আপ " +
                "এলে Allow চাপো",
            isNext = nextIndex == 2,
            onClick = { stepOpeners[2]() },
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
            doThis = if (fullScreenNeeded) "\"ফুল-স্ক্রিন নোটিফিকেশন\" সুইচ ON করো" else null,
            isNext = nextIndex == 3,
            onClick = { stepOpeners[3]() }
        )
        PermissionChecklistItem(
            title = "৫. অজানা অ্যাপ ইনস্টল",
            why = "অ্যাপের ভেতর থেকে আপডেট ইনস্টল করতে লাগবে।",
            granted = canInstallUnknownApps,
            button = "সেটিংস খুলো",
            doThis = "পেজে \"এই উৎস থেকে অনুমতি দাও\" ON করো",
            isNext = nextIndex == 4,
            onClick = { stepOpeners[4]() }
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
        GreenButton(
            text = "ড্যাশবোর্ডে যাও",
            onClick = {
                guidedRunning = false
                onDone()
            }
        )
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
 *
 * The grant returns a WhitelistTestResult, not a Boolean: Success,
 * NoPrivilege, BindFailed, CommandFailed, VerifyFailed,
 * ShizukuNotRunning, ShizukuNotGranted — each with a Bengali
 * message() shown as the result line. "পরীক্ষা করো" runs the same
 * grant and shows its message; "অটো ছাড় দাও" does the same and
 * flips the battery row to ✓ on Success. A diagnosis line
 * (diagnoseShizuku) shows the Shizuku path's current state in
 * Bengali, refreshed with every snapshot.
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
    // Bengali diagnosis of the Shizuku path right now (from
    // ShizukuHelper.diagnoseShizuku) — refreshed together with the
    // privilege snapshot, so it never goes stale.
    var diagnosis by remember { mutableStateOf<String?>(null) }

    fun refreshPriv() {
        scope.launch {
            privBusy = true
            privState = ShizukuHelper.snapshot(context)
            diagnosis = ShizukuHelper.diagnoseShizuku(context)
            privBusy = false
        }
    }

    LaunchedEffect(Unit) {
        privBusy = true
        privState = ShizukuHelper.snapshot(context)
        diagnosis = ShizukuHelper.diagnoseShizuku(context)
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

    GlowCard {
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
        if (diagnosis != null) {
            Text(diagnosis!!, style = MaterialTheme.typography.bodyMedium)
        }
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
            GreenOutlineButton(
                text = "Shizuku অনুমতি চাও",
                onClick = {
                    if (!ShizukuHelper.requestShizukuPermission()) {
                        privNote = "Shizuku চালু নেই — Shizuku অ্যাপ খুলে Start করো"
                        refreshPriv()
                    }
                }
            )
        }
        // Shizuku installed but its server is not running → open it.
        if (shizuku == ShizukuHelper.ShizukuState.NOT_RUNNING && !privBusy) {
            GreenOutlineButton(
                text = "Shizuku অ্যাপ খুলো",
                onClick = {
                    if (!ShizukuHelper.openShizukuApp(context)) {
                        privNote = "Shizuku অ্যাপ খুলছে না — নিজে খুলে Start করো"
                    }
                }
            )
            Text(
                "Shizuku অ্যাপে Start চাপো (ওয়্যারলেস ডিবাগিং বা রুট দিয়ে), তারপর এখানে ফিরে এসো।",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        // su binary exists but access untested → test it (may pop the
        // Magisk prompt — only on this tap, never on its own).
        if (root == ShizukuHelper.RootState.PRESENT && !privBusy) {
            GreenOutlineButton(
                text = "রুট পরীক্ষা করো",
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
                }
            )
        }
        // Privilege available → the one-tap auto grant. The grant now
        // returns a WhitelistTestResult (not a Boolean): every outcome
        // — Success, NoPrivilege, BindFailed, CommandFailed,
        // VerifyFailed, ShizukuNotRunning, ShizukuNotGranted — carries
        // its own Bengali message() shown to the user. "পরীক্ষা করো"
        // runs the same grant and shows the result: it really grants,
        // so on Success the battery row flips to ✓ here too.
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
                GreenButton(
                    text = "অটো ছাড় দাও",
                    onClick = {
                        scope.launch {
                            privBusy = true
                            val result = ShizukuHelper.grantBatteryExemption(context)
                            privNote = result.message()
                            if (result is ShizukuHelper.WhitelistTestResult.Success) {
                                onAutoGranted()
                            }
                            privState = ShizukuHelper.snapshot(context)
                            diagnosis = ShizukuHelper.diagnoseShizuku(context)
                            privBusy = false
                        }
                    }
                )
            }
            GreenOutlineButton(
                text = "পরীক্ষা করো",
                onClick = {
                    scope.launch {
                        privBusy = true
                        val result = ShizukuHelper.grantBatteryExemption(context)
                        privNote = result.message()
                        if (result is ShizukuHelper.WhitelistTestResult.Success) {
                            onAutoGranted()
                        }
                        privState = ShizukuHelper.snapshot(context)
                        diagnosis = ShizukuHelper.diagnoseShizuku(context)
                        privBusy = false
                    }
                }
            )
        }
        // Neither Shizuku nor root → offer to install Shizuku.
        if (shizuku == ShizukuHelper.ShizukuState.NOT_INSTALLED &&
            root == ShizukuHelper.RootState.NOT_FOUND && !privBusy
        ) {
            GreenOutlineButton(
                text = "Shizuku ইনস্টল করো",
                onClick = { ShizukuHelper.openShizukuPlayStore(context) }
            )
        }
    }
}

/** One checklist row: why (Bengali), live ✓ status, what to tap on the
 * system page (a big primary-coloured "ওখানে গিয়ে করো:" box, shown
 * only while the step is still missing), and the button that opens the
 * exact system page.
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
    GlowCard {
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
        // The "what to tap on the page" instruction is a BIG,
        // primary-coloured box — not a small hint line. It shows only
        // while the step is still missing, and its text matches that
        // step's real system page.
        if (!granted && !notNeeded && doThis != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        ElectricGreen.copy(alpha = 0.12f),
                        RoundedCornerShape(12.dp)
                    )
                    .border(1.5.dp, ElectricGreen, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "ওখানে গিয়ে করো:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        doThis,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (!granted && !notNeeded && extraHint != null) {
            Text(
                extraHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (button != null && !granted && !notNeeded) {
            GreenOutlineButton(
                text = if (attempted) "আবার চেষ্টা করো" else button,
                onClick = { attempted = true; onClick() }
            )
        }
        if (extraButton != null && onExtraClick != null && !granted && !notNeeded) {
            GreenOutlineButton(
                text = extraButton,
                onClick = { attempted = true; onExtraClick() }
            )
        }
    }
}

@Composable
private fun SetupStep(title: String, body: String, button: String, onClick: () -> Unit) {
    GlowCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium)
        GreenOutlineButton(text = button, onClick = onClick)
    }
}
