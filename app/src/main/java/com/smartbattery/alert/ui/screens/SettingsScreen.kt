package com.smartbattery.alert.ui.screens

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.AppSettings
import com.smartbattery.alert.BatteryViewModel
import com.smartbattery.alert.OperatingMode
import com.smartbattery.alert.ThresholdSetting

@Composable
fun SettingsScreen(settings: AppSettings, viewModel: BatteryViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val tonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        viewModel.setAlarmToneUri(uri?.toString())
    }
    var customText by remember(settings.customPercent) { mutableStateOf(settings.customPercent.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Operating mode", style = MaterialTheme.typography.titleMedium)
                ModeRow(
                    label = "Background OFF",
                    description = "Completely manual. No automatic background checking.",
                    selected = settings.mode == OperatingMode.BACKGROUND_OFF,
                    onClick = { viewModel.setMode(OperatingMode.BACKGROUND_OFF) }
                )
                ModeRow(
                    label = "Smart Event Mode",
                    description = "Automatic, event-driven monitoring with minimal battery use.",
                    selected = settings.mode == OperatingMode.SMART_EVENT,
                    onClick = { viewModel.setMode(OperatingMode.SMART_EVENT) }
                )
                SwitchRow(
                    label = "Backup checking (15-min WorkManager)",
                    checked = settings.backupChecking,
                    enabled = settings.mode == OperatingMode.SMART_EVENT,
                    onChange = { viewModel.setBackupChecking(it) }
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Alarm", style = MaterialTheme.typography.titleMedium)
                SwitchRow("Alarm sound", settings.alarmSound, true) { viewModel.setAlarmSound(it) }
                SwitchRow("Vibration", settings.vibration, true) { viewModel.setVibration(it) }
                OutlinedButton(
                    onClick = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose alarm tone")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            settings.alarmToneUri?.let {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
                            }
                        }
                        tonePicker.launch(intent)
                    }
                ) { Text(if (settings.alarmToneUri == null) "Choose alarm tone (system default)" else "Change alarm tone") }
                Text(
                    "The alarm uses your phone's Alarm Volume exactly as set. " +
                        "This app never raises, lowers or changes any volume.",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Alert thresholds", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Each threshold fires once per charging cycle. " +
                        "Unplugging the charger — or dropping below the threshold — re-arms it.",
                    style = MaterialTheme.typography.labelMedium
                )
                settings.thresholds.forEach { threshold ->
                    ThresholdEditor(threshold = threshold, onChange = { viewModel.setThreshold(it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("Custom %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Button(onClick = {
                        customText.toIntOrNull()?.let { viewModel.setCustomPercent(it) }
                    }) { Text("Save") }
                }
            }
        }

        Button(onClick = { viewModel.resetSettings() }) { Text("Reset settings to defaults") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onBack) { Text("Back to dashboard") }
    }
}

@Composable
private fun ModeRow(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.labelMedium)
        }
        OutlinedButton(onClick = onClick, enabled = !selected) {
            Text(if (selected) "Active" else "Use")
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun ThresholdEditor(threshold: ThresholdSetting, onChange: (ThresholdSetting) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("${threshold.percent}%", style = MaterialTheme.typography.titleMedium)
        SwitchRow("Enabled", threshold.enabled, true) { onChange(threshold.copy(enabled = it)) }
        SwitchRow("Notification", threshold.notification, threshold.enabled) {
            onChange(threshold.copy(notification = it))
        }
        SwitchRow("Alarm sound", threshold.alarm, threshold.enabled) {
            onChange(threshold.copy(alarm = it))
        }
        SwitchRow("Vibration", threshold.vibration, threshold.enabled) {
            onChange(threshold.copy(vibration = it))
        }
    }
}
