package com.smartbattery.alert.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.AlarmManagerHelper
import com.smartbattery.alert.AppSettings
import com.smartbattery.alert.BatteryInfo
import com.smartbattery.alert.BatteryManagerHelper
import com.smartbattery.alert.BatteryViewModel
import com.smartbattery.alert.ChargingEstimate
import com.smartbattery.alert.OperatingMode
import com.smartbattery.alert.UpdateDownloadState
import com.smartbattery.alert.UpdateInfo
import com.smartbattery.alert.ui.components.BatteryRing
import com.smartbattery.alert.ui.components.SkeletonBox
import com.smartbattery.alert.ui.theme.DangerRed
import com.smartbattery.alert.ui.theme.ElectricGreen

@Composable
fun DashboardScreen(
    battery: BatteryInfo,
    settings: AppSettings,
    alarmPlaying: Boolean,
    notificationGranted: Boolean,
    estimate: ChargingEstimate,
    viewModel: BatteryViewModel,
    updateAvailable: UpdateInfo?,
    updateDownloadState: UpdateDownloadState,
    onOpenSettings: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenHistory: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onDismissUpdate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Smart Battery Alert Pro", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        // "অ্যাপ সম্পূর্ণ বন্ধ" (Part C, issue 10): shown first, even
        // before any battery reading arrives, so the stopped state is
        // never hidden behind the skeleton.
        if (settings.appFullyStopped) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "⛔ অ্যাপ সম্পূর্ণ বন্ধ আছে",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        "কোনো অ্যালার্ম, নোটিফিকেশন বা ব্যাকগ্রাউন্ড চেক চলবে না — " +
                            "অ্যাপ এখন শূন্য চার্জ খাবে।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(
                        onClick = { viewModel.setAppFullyStopped(false) },
                        modifier = Modifier.heightIn(min = 56.dp)
                    ) { Text("আবার চালু করো") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // First launch: no battery reading yet — show skeleton
        // placeholders (the menarul.tech-style shimmer) instead of a
        // blank screen or a spinner.
        if (battery.levelPercent < 0) {
            SkeletonBox(Modifier.size(220.dp))
            Spacer(Modifier.height(8.dp))
            SkeletonBox(Modifier.width(140.dp).height(32.dp))
            Spacer(Modifier.height(16.dp))
            SkeletonBox(Modifier.fillMaxWidth().height(200.dp))
            Spacer(Modifier.height(16.dp))
            Text("ব্যাটারি তথ্য আসছে…", style = MaterialTheme.typography.bodyMedium)
            return@Column
        }

        BatteryRing(levelPercent = battery.levelPercent)
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                battery.isFull -> "Full"
                battery.isCharging -> "Charging"
                else -> "Discharging"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = if (battery.isCharging) ElectricGreen else MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(16.dp))

        if (battery.isCharging && !battery.isFull && battery.levelPercent in 0..99) {
            ChargingEstimateCard(estimate = estimate)
            Spacer(Modifier.height(16.dp))
        }

        if (!battery.temperatureCelsius.isNaN() && battery.temperatureCelsius >= 40f) {
            Text(
                text = "⚠ ব্যাটারি গরম — %.1f °C, চার্জার খুলে ঠান্ডা হতে দাও".format(battery.temperatureCelsius),
                style = MaterialTheme.typography.titleMedium,
                color = DangerRed
            )
            Spacer(Modifier.height(16.dp))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("Charging type", BatteryManagerHelper.chargingTypeLabel(battery.chargingType))
                InfoRow(
                    "Temperature",
                    if (battery.temperatureCelsius.isNaN()) "—" else "%.1f °C".format(battery.temperatureCelsius)
                )
                InfoRow(
                    "Voltage",
                    if (battery.voltageVolts.isNaN()) "—" else "%.2f V".format(battery.voltageVolts)
                )
                InfoRow(
                    "Mode",
                    if (settings.mode == OperatingMode.SMART_EVENT) "Smart Event Mode" else "Background OFF (manual)"
                )
                InfoRow("Alarm", if (alarmPlaying) "RINGING" else "Idle")
                InfoRow(
                    "Notification permission",
                    if (notificationGranted) "Granted" else "Not granted — tap Setup"
                )
                InfoRow(
                    "Background monitoring",
                    if (settings.mode == OperatingMode.SMART_EVENT) {
                        if (settings.backupChecking) "Event-driven + 15-min backup" else "Event-driven only"
                    } else {
                        "OFF — Check Now only"
                    }
                )
                InfoRow(
                    "Alarm volume",
                    "%.0f%% of phone Alarm Volume (never changed by this app)".format(
                        AlarmManagerHelper.alarmVolumeFraction(
                            LocalContext.current
                        ) * 100
                    )
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        // "অ্যাপ সম্পূর্ণ বন্ধ" toggle (Part C, issue 10): visible while
        // the app is running, so the user can stop everything from here
        // without opening Settings. When stopped, the red banner above
        // replaces this card.
        if (!settings.appFullyStopped) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "অ্যাপ সম্পূর্ণ বন্ধ",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.appFullyStopped,
                            onCheckedChange = { viewModel.setAppFullyStopped(it) }
                        )
                    }
                    Text(
                        "চালু করলে সব ব্যাকগ্রাউন্ড কাজ বন্ধ হবে — কোনো অ্যালার্ম, " +
                            "নোটিফিকেশন বা ১৫ মিনিটের ব্যাকআপ চেক চলবে না। " +
                            "আবার বন্ধ করলে আগের মোডেই ফিরবে।",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { viewModel.refreshNow() },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("Check Now") }
            OutlinedButton(
                onClick = { viewModel.testNotification() },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("Test Notification") }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { viewModel.testAlarm() },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("Test Alarm") }
            Button(
                onClick = { viewModel.stopAlarm() },
                enabled = alarmPlaying,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
            ) { Text("Stop Alarm") }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("Settings") }
            OutlinedButton(
                onClick = onOpenSetup,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("Advanced Setup") }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenGuide,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("কীভাবে ব্যবহার করবে") }
            OutlinedButton(
                onClick = onOpenHistory,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) { Text("চার্জিং ইতিহাস") }
        }
        Spacer(Modifier.height(8.dp))
        when (updateDownloadState) {
            UpdateDownloadState.Downloading -> {
                Text("আপডেট ডাউনলোড হচ্ছে…", style = MaterialTheme.typography.bodyMedium)
            }
            is UpdateDownloadState.Failed -> {
                Text(
                    updateDownloadState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DangerRed
                )
            }
            UpdateDownloadState.Idle -> {
                // Nothing to show.
            }
        }
        Text(
            text = "Android and Xiaomi HyperOS may delay background events. " +
                "See Advanced Setup — no app can guarantee every background event.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
    }

    // New version available: one-tap download + install.
    if (updateAvailable != null) {
        val info = updateAvailable
        AlertDialog(
            onDismissRequest = onDismissUpdate,
            title = { Text("নতুন আপডেট এসেছে") },
            text = {
                Text(
                    "ভার্সন ${info.versionName} এসেছে।" +
                        if (info.notes.isNotBlank()) "\n${info.notes}" else ""
                )
            },
            confirmButton = {
                Button(
                    onClick = onDownloadUpdate,
                    modifier = Modifier.heightIn(min = 56.dp)
                ) { Text("ডাউনলোড ও ইনস্টল করো") }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissUpdate) { Text("পরে") }
            }
        )
    }
}

@Composable
private fun ChargingEstimateCard(estimate: ChargingEstimate) {
    val context = LocalContext.current
    val timeFormat = remember(context) {
        android.text.format.DateFormat.getTimeFormat(context)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Charging estimate", style = MaterialTheme.typography.titleMedium)
            when (val e = estimate) {
                is ChargingEstimate.Ready -> {
                    EstimateRow("Charging speed", "%.1f %%/min".format(e.ratePercentPerMin))
                    EstimateRow("Full in", "~${e.minutesToFull} min")
                    EstimateRow(
                        "Ready at",
                        timeFormat.format(java.util.Date(e.readyAtMillis))
                    )
                    if (e.nextThresholdPercent != null && e.minutesToNextThreshold != null) {
                        EstimateRow("${e.nextThresholdPercent}% in", "~${e.minutesToNextThreshold} min")
                    }
                    if (e.currentMa != null) {
                        val power = e.powerWatts?.let { " · %.1f W".format(it) }.orEmpty()
                        EstimateRow("Charging current", "${e.currentMa} mA$power")
                    }
                    Text(
                        "Estimate from the recent charging rate — it moves if charging slows down near full.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                }
                ChargingEstimate.Calculating -> {
                    Text(
                        "Calculating… — the level has to rise 1% first.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                ChargingEstimate.NotCharging -> {
                    // The card is only shown while charging, so this
                    // just means no reading has fed the sampler yet —
                    // never leave the card blank while charging.
                    Text(
                        "হিসাব হচ্ছে… — চার্জের গতি মাপা হচ্ছে।",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun EstimateRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        Text(value)
    }
}
