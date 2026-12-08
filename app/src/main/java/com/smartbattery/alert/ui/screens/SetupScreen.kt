package com.smartbattery.alert.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Advanced Setup: honest explanation of what Android allows and what it
 * does not, plus shortcuts to the exact system screens. This screen never
 * claims that a battery-optimization exemption guarantees every event —
 * on Xiaomi HyperOS / MIUI and Samsung, background delivery can still be
 * delayed or stopped by the manufacturer.
 */
@Composable
fun SetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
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
                "polling, so it uses almost no battery. But Android may still " +
                "restrict background work — especially Xiaomi HyperOS / MIUI " +
                "and Samsung. These steps make delivery as reliable as Android allows.",
            style = MaterialTheme.typography.bodyMedium
        )
        SetupStep(
            title = "1. Allow notifications",
            body = "Without this, no battery alert can appear. Android 13+ asks for this permission at first launch.",
            button = "Open notification settings",
            onClick = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                context.startActivity(intent)
            }
        )
        SetupStep(
            title = "2. Ignore battery optimizations",
            body = "Settings → Apps → Smart Battery Alert Pro → Battery → Unrestricted. " +
                "This helps WorkManager backup checks run on time. It does NOT guarantee every event.",
            button = "Open battery optimization settings",
            onClick = {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        )
        SetupStep(
            title = "3. Xiaomi HyperOS / MIUI: Auto Start + background activity",
            body = "Security app → Permissions → Autostart → allow this app. " +
                "Then App info → Battery saver → No restrictions, and lock the app in Recents " +
                "so HyperOS does not swipe-kill it. Without this, HyperOS can stop events after the app is closed.",
            button = "Open app settings",
            onClick = { openAppDetails(context) }
        )
        SetupStep(
            title = "4. Samsung: background restrictions",
            body = "Settings → Battery → Background usage limits → Never sleeping apps → add this app. " +
                "Also check that the app is not in Deep sleeping apps.",
            button = "Open app settings",
            onClick = { openAppDetails(context) }
        )
        SetupStep(
            title = "5. System battery settings",
            body = "Check the phone's own battery settings if alerts arrive late after the phone has been idle for hours (Doze mode).",
            button = "Open battery settings",
            onClick = {
                context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            }
        )
        SetupStep(
            title = "6. Lock-screen alarm screen (Android 14+)",
            body = "When a threshold fires, the big alarm screen should appear over the lock screen. " +
                "If it does not, open notification settings and turn on full-screen notifications for this app. " +
                "If it stays off, you still get a high-priority heads-up notification instead.",
            button = "Open notification settings",
            onClick = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                context.startActivity(intent)
            }
        )
        Text(
            "Root / system-app installation is documented in README.md only. " +
                "This app never modifies system partitions and never obtains root access itself.",
            style = MaterialTheme.typography.labelMedium
        )
        OutlinedButton(onClick = onBack) { Text("Back to dashboard") }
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

private fun openAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}
