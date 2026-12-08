package com.smartbattery.alert.ui.screens

import android.content.Intent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.PermissionChecker

/**
 * Advanced Setup + first-launch permission checklist.
 *
 * First launch opens this screen: every permission the app needs is one
 * checklist row — one Bengali line saying why, a live ✓ status, and a
 * button that opens the exact system page (or the system dialog). Coming
 * back from a settings page re-checks the status (MainActivity.onResume
 * → viewModel.refreshNow), so a granted permission shows ✓ right away.
 *
 * This screen is NOT first-launch-only: MainActivity shows it again on
 * every launch while any checklist permission is still missing (the
 * setupDone flag survives app updates, so a user who updated without
 * ever granting a permission would otherwise never see this list
 * again). The "ড্যাশবোর্ডে যাও" button always lets the user skip.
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
                "বাটন চাপলেই ঠিক ওই সেটিংস পেজে যাবে। ফিরে এলে পাশে ✓ দেখাবে। " +
                "কোনোটা না দিলেও অ্যাপ চলবে, শুধু ওই কাজটা হবে না।",
            style = MaterialTheme.typography.bodyMedium
        )
        PermissionChecklistItem(
            title = "১. নোটিফিকেশন",
            why = "অ্যালার্ম আর সতর্কতা দেখাতে লাগবে — না দিলে কিছুই দেখতে পারবে না।",
            granted = notificationGranted,
            button = "অনুমতি দাও",
            onClick = onRequestNotificationPermission
        )
        PermissionChecklistItem(
            title = "২. ব্যাটারি অপটিমাইজেশন ছাড়",
            why = "চার্জিং অ্যালার্ট ঠিক সময়ে বাজতে দেবে; ফোন ব্যাকআপ চেক আটকে রাখবে না।",
            granted = batteryOptimizationExempt,
            button = "ছাড় দাও",
            onClick = { PermissionChecker.openIgnoreBatteryOptimizationRequest(context) }
        )
        PermissionChecklistItem(
            title = "৩. অন্য অ্যাপের উপরে দেখাও",
            why = "লক স্ক্রিনের উপরে বড় \"চার্জ থেকে খুলো\" অ্যালার্ম স্ক্রিন দেখাতে লাগবে — " +
                "বিশেষ করে Xiaomi HyperOS / MIUI ফোনে এটা ছাড়া অ্যালার্ম স্ক্রিন আসে না।",
            granted = overlayGranted,
            button = "সেটিংস খুলো",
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
            onClick = { PermissionChecker.openFullScreenIntentSettings(context) }
        )
        PermissionChecklistItem(
            title = "৫. অজানা অ্যাপ ইনস্টল",
            why = "অ্যাপের ভেতর থেকে আপডেট ইনস্টল করতে লাগবে।",
            granted = canInstallUnknownApps,
            button = "সেটিংস খুলো",
            onClick = { PermissionChecker.openUnknownSourcesSettings(context) }
        )
        Text("আরও ভালো করতে (ঐচ্ছিক)", style = MaterialTheme.typography.titleMedium)
        SetupStep(
            title = "Xiaomi HyperOS / MIUI",
            body = "এই অ্যাপ ব্যাকগ্রাউন্ডে চালু থাকে না — ব্যাটারি ইভেন্ট এলেই জাগে, " +
                "তাই চার্জ প্রায় খায় না। HyperOS কোনো অ্যাপের ইভেন্ট আটকে রাখলে " +
                "অ্যালার্ম দেরিতে আসতে পারে; এটা ফোনের নিজের নিয়ম — অ্যাপ জোর " +
                "করে চালু থাকবে না, Auto Start চাওয়া হয় না।",
            button = "অ্যাপ সেটিংস খুলো",
            onClick = { PermissionChecker.openAppDetails(context) }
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
            "Root / system-app installation is documented in README.md only. " +
                "This app never modifies system partitions and never obtains root access itself.",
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

/** One checklist row: why (Bengali), live ✓ status, and the button that opens the exact system page.
 *
 * "attempted" is remembered per row: once the user has tapped the
 * button and come back from the settings page, a still-missing
 * permission no longer shows the plain "এখনো দেওয়া হয়নি" — it shows
 * "চালু হয়নি — আবার চেষ্টা করো" and the button becomes "আবার চেষ্টা
 * করো". The status itself is re-read from the system on every
 * onResume (MainActivity → viewModel.refreshNow), so this message
 * only appears when the real granted state is still false.
 */
@Composable
private fun PermissionChecklistItem(
    title: String,
    why: String,
    granted: Boolean,
    notNeeded: Boolean = false,
    button: String?,
    onClick: () -> Unit,
    extraHint: String? = null,
    extraButton: String? = null,
    onExtraClick: (() -> Unit)? = null
) {
    var attempted by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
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
        if (!granted && !notNeeded && extraHint != null) {
            Text(
                extraHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (button != null && !granted && !notNeeded) {
            OutlinedButton(onClick = { attempted = true; onClick() }) {
                Text(if (attempted) "আবার চেষ্টা করো" else button)
            }
        }
        if (extraButton != null && onExtraClick != null && !granted && !notNeeded) {
            OutlinedButton(onClick = { attempted = true; onExtraClick() }) {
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
        OutlinedButton(onClick = onClick) { Text(button) }
    }
}
