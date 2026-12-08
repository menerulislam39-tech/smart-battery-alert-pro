package com.smartbattery.alert.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.smartbattery.alert.toBengaliDigits
import com.smartbattery.alert.ui.components.BatteryRing
import com.smartbattery.alert.ui.components.GlowCard
import com.smartbattery.alert.ui.components.GreenButton
import com.smartbattery.alert.ui.components.GreenOutlineButton
import com.smartbattery.alert.ui.components.SkeletonBox
import com.smartbattery.alert.ui.theme.DangerRed
import com.smartbattery.alert.ui.theme.ElectricGreen

/**
 * Home dashboard — the user's UI design: dark black-green, big
 * glowing battery ring, three stat cards, green pill buttons.
 * Navigation lives in the bottom nav (MainActivity); this screen
 * shows state and actions only.
 */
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

        // "অ্যাপ সম্পূর্ণ বন্ধ": shown first, even before any battery
        // reading arrives, so the stopped state is never hidden
        // behind the skeleton.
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
                        "অ্যাপ সম্পূর্ণ বন্ধ আছে",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        "কোনো অ্যালার্ম, নোটিফিকেশন বা ব্যাকগ্রাউন্ড চেক চলবে না — " +
                            "অ্যাপ এখন শূন্য চার্জ খাবে।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    GreenButton(
                        text = "আবার চালু করো",
                        onClick = { viewModel.setAppFullyStopped(false) }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // First launch: no battery reading yet — show skeleton
        // placeholders instead of a blank screen or a spinner.
        if (battery.levelPercent < 0) {
            SkeletonBox(Modifier.size(240.dp))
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
                battery.isFull -> "সম্পূর্ণ"
                battery.isCharging -> "চার্জ হচ্ছে"
                else -> "চার্জ কমছে"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = if (battery.isCharging) ElectricGreen else MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(16.dp))

        // Design's three stat cards: Health / Temperature / Speed.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatCard(
                label = "স্বাস্থ্য",
                value = BatteryManagerHelper.healthLabel(battery.health),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "তাপমাত্রা",
                value = if (battery.temperatureCelsius.isNaN()) {
                    "—"
                } else {
                    "${toBengaliDigits("%.1f".format(battery.temperatureCelsius))}°C"
                },
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "গতি",
                value = if (battery.isCharging && battery.chargingCurrentMa != null) {
                    "+${toBengaliDigits(battery.chargingCurrentMa)} mA"
                } else {
                    "—"
                },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(16.dp))

        // Design's "Full Charge" pill, while charging.
        if (battery.isCharging && !battery.isFull && battery.levelPercent in 0..99) {
            when (val e = estimate) {
                is ChargingEstimate.Ready -> {
                    FullChargePill("ফুল চার্জ: ${minutesText(e.minutesToFull)}")
                }
                ChargingEstimate.Calculating -> {
                    FullChargePill("ফুল চার্জ: হিসাব হচ্ছে…")
                }
                ChargingEstimate.NotCharging -> {
                    // Card below still shows the estimate detail.
                }
            }
            Spacer(Modifier.height(16.dp))
            ChargingEstimateCard(estimate = estimate)
            Spacer(Modifier.height(16.dp))
        }

        if (!battery.temperatureCelsius.isNaN() && battery.temperatureCelsius >= 40f) {
            Text(
                text = "ব্যাটারি গরম — ${toBengaliDigits("%.1f".format(battery.temperatureCelsius))} °C, চার্জার খুলে ঠান্ডা হতে দাও",
                style = MaterialTheme.typography.titleMedium,
                color = DangerRed
            )
            Spacer(Modifier.height(16.dp))
        }

        GlowCard {
            InfoRow("চার্জের ধরন", BatteryManagerHelper.chargingTypeLabel(battery.chargingType))
            InfoRow(
                "তাপমাত্রা",
                if (battery.temperatureCelsius.isNaN()) "—" else "${toBengaliDigits("%.1f".format(battery.temperatureCelsius))} °C"
            )
            InfoRow(
                "ভোল্টেজ",
                if (battery.voltageVolts.isNaN()) "—" else "${toBengaliDigits("%.2f".format(battery.voltageVolts))} V"
            )
            InfoRow(
                "চালার মোড",
                if (settings.mode == OperatingMode.SMART_EVENT) "Smart Event" else "ব্যাকগ্রাউন্ড বন্ধ"
            )
            InfoRow("অ্যালার্ম", if (alarmPlaying) "বাজছে" else "বন্ধ")
            InfoRow(
                "নোটিফিকেশন",
                if (notificationGranted) "দেওয়া আছে" else "দেওয়া হয়নি — সেটআপে যাও"
            )
            InfoRow(
                "ব্যাকগ্রাউন্ড",
                if (settings.mode == OperatingMode.SMART_EVENT) {
                    if (settings.backupChecking) "ইভেন্ট + ১৫ মিনিট ব্যাকআপ" else "শুধু ইভেন্ট"
                } else {
                    "বন্ধ — শুধু এখনই চেক করো"
                }
            )
            InfoRow(
                "অ্যালার্মের ভলিউম",
                "ফোনের অ্যালার্ম ভলিউমের ${toBengaliDigits("%.0f".format(AlarmManagerHelper.alarmVolumeFraction(LocalContext.current) * 100))}% — অ্যাপ নিজে বদলায় না"
            )
        }

        Spacer(Modifier.height(16.dp))
        // "অ্যাপ সম্পূর্ণ বন্ধ" toggle: visible while the app is
        // running, so the user can stop everything from here without
        // opening Settings. When stopped, the red banner above
        // replaces this card.
        if (!settings.appFullyStopped) {
            GlowCard {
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
            Spacer(Modifier.height(16.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GreenButton(
                text = "এখনই চেক করো",
                onClick = { viewModel.checkNow() },
                modifier = Modifier.weight(1f),
                fontSize = 15
            )
            GreenOutlineButton(
                text = "নোটিফিকেশন পরীক্ষা",
                onClick = { viewModel.testNotification() },
                // Without the permission the tap silently did nothing
                // — a dead button. Disabled instead; the info row
                // above already says "দেওয়া হয়নি — সেটআপে যাও".
                enabled = notificationGranted,
                modifier = Modifier.weight(1f),
                fontSize = 15
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GreenOutlineButton(
                text = "অ্যালার্ম পরীক্ষা",
                onClick = { viewModel.testAlarm() },
                modifier = Modifier.weight(1f),
                fontSize = 15
            )
            GreenButton(
                text = "অ্যালার্ম বন্ধ করো",
                onClick = { viewModel.stopAlarm() },
                enabled = alarmPlaying,
                modifier = Modifier.weight(1f),
                danger = true,
                fontSize = 15
            )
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
            text = "অ্যান্ড্রয়েড আর HyperOS ব্যাকগ্রাউন্ড ইভেন্ট দেরি করাতে পারে। " +
                "সেটআপ দেখো — কোনো অ্যাপই সব ব্যাকগ্রাউন্ড ইভেন্টের গ্যারান্টি দিতে পারে না।",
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

/** "১২ মিনিট" / "১ ঘণ্টা ১২ মিনিট" — Bengali digits, one place. */
private fun minutesText(minutes: Int): String {
    return if (minutes < 60) {
        "~${toBengaliDigits(minutes)} মিনিট"
    } else {
        "~${toBengaliDigits(minutes / 60)} ঘণ্টা ${toBengaliDigits(minutes % 60)} মিনিট"
    }
}

/** The design's bright green "Full Charge" pill. */
@Composable
private fun FullChargePill(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ElectricGreen),
        shape = RoundedCornerShape(24.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = androidx.compose.ui.graphics.Color.Black,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = ElectricGreen
            )
        }
    }
}

@Composable
private fun ChargingEstimateCard(estimate: ChargingEstimate) {
    val context = LocalContext.current
    val timeFormat = remember(context) {
        android.text.format.DateFormat.getTimeFormat(context)
    }
    GlowCard {
        Text("চার্জের হিসাব", style = MaterialTheme.typography.titleMedium)
        when (val e = estimate) {
            is ChargingEstimate.Ready -> {
                EstimateRow(
                    "চার্জের গতি",
                    "${toBengaliDigits("%.1f".format(e.ratePercentPerMin))} %/মিনিট"
                )
                EstimateRow("ফুল হবে", minutesText(e.minutesToFull))
                EstimateRow(
                    "রেডি হবে",
                    toBengaliDigits(timeFormat.format(java.util.Date(e.readyAtMillis)))
                )
                if (e.nextThresholdPercent != null && e.minutesToNextThreshold != null) {
                    EstimateRow(
                        "${toBengaliDigits(e.nextThresholdPercent)}% হবে",
                        minutesText(e.minutesToNextThreshold)
                    )
                }
                if (e.currentMa != null) {
                    val power = e.powerWatts?.let { " · ${toBengaliDigits("%.1f".format(it))} W" }.orEmpty()
                    EstimateRow("চার্জের কারেন্ট", "${toBengaliDigits(e.currentMa)} mA$power")
                }
                Text(
                    "শেষের চার্জের গতি থেকে হিসাব — ফুলের কাছে গতি কমলে সময় বদলাবে।",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )
            }
            ChargingEstimate.Calculating -> {
                Text(
                    "হিসাব হচ্ছে… — লেভেল ১% বাড়তে হবে।",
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
