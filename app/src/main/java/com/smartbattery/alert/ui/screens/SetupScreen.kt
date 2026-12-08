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
    fullScreenIntentAllowed: Boolean,
    canInstallUnknownApps: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val fullScreenNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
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
            title = "৩. ফুল-স্ক্রিন নোটিফিকেশন (Android 14+)",
            why = "লক স্ক্রিনের উপরে বড় \"চার্জ থেকে খুলো\" স্ক্রিন দেখাতে লাগবে।",
            granted = fullScreenIntentAllowed,
            notNeeded = !fullScreenNeeded,
            button = if (fullScreenNeeded) "সেটিংস খুলো" else null,
            onClick = { PermissionChecker.openFullScreenIntentSettings(context) }
        )
        PermissionChecklistItem(
            title = "৪. অজানা অ্যাপ ইনস্টল",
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

/** One checklist row: why (Bengali), live ✓ status, and the button that opens the exact system page. */
@Composable
private fun PermissionChecklistItem(
    title: String,
    why: String,
    granted: Boolean,
    notNeeded: Boolean = false,
    button: String?,
    onClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(why, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = when {
                notNeeded -> "✓ এই ফোনে দরকার নেই"
                granted -> "✓ দেওয়া হয়েছে"
                else -> "এখনো দেওয়া হয়নি"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (granted || notNeeded) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error
        )
        if (button != null && !granted && !notNeeded) {
            OutlinedButton(onClick = onClick) { Text(button) }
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
