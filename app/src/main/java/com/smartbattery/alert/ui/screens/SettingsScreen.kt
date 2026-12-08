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
import androidx.compose.foundation.layout.heightIn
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
import com.smartbattery.alert.AppUpdater
import com.smartbattery.alert.BatteryViewModel
import com.smartbattery.alert.ConnectionAlertSetting
import com.smartbattery.alert.OperatingMode
import com.smartbattery.alert.ThresholdSetting
import com.smartbattery.alert.UpdateDownloadState
import com.smartbattery.alert.UpdateInfo

/** Bengali digits -> ASCII, lowercase, trimmed — so "৮৫%" and "85" match the same settings. */
private fun normalizeQuery(query: String): String = buildString {
    query.trim().lowercase().forEach { c ->
        append(if (c in '০'..'৯') ('0' + (c - '০')) else c)
    }
}

private fun matchesQuery(query: String, vararg keywords: String): Boolean {
    val q = normalizeQuery(query)
    if (q.isBlank()) return true
    return keywords.any { normalizeQuery(it).contains(q) }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    viewModel: BatteryViewModel,
    updateAvailable: UpdateInfo?,
    updateCheckStatus: String?,
    updateDownloadState: UpdateDownloadState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val tonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        viewModel.setAlarmToneUri(uri?.toString())
    }
    var customText by remember(settings.customPercent) { mutableStateOf(settings.customPercent.toString()) }
    var customSaved by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val showMode = matchesQuery(query, "mode", "মোড", "background", "ব্যাকগ্রাউন্ড", "smart event", "backup", "ব্যাকআপ", "বন্ধ", "সম্পূর্ণ বন্ধ", "stop", "থামাও")
    val showAlarm = matchesQuery(query, "alarm", "অ্যালার্ম", "sound", "সাউন্ড", "vibration", "ভাইব্রেশন", "tone", "টোন", "voice", "ভয়েস", "speak", "বলো")
    val showThresholds = matchesQuery(query, "threshold", "থ্রেশহোল্ড", "custom", "কাস্টম", "percent", "%") ||
        normalizeQuery(query).any { it.isDigit() }
    val showConnection = matchesQuery(query, "connection", "কানেকশন", "wifi", "ওয়াইফাই", "charger", "চার্জার")
    val showOverheat = matchesQuery(query, "overheat", "গরম", "temperature", "তাপমাত্রা", "40")
    val showRepeat = matchesQuery(query, "repeat", "রিমাইন্ডার", "full", "১০০%", "100")
    val showUpdate = matchesQuery(query, "update", "আপডেট")
    val anyVisible = showMode || showAlarm || showThresholds || showConnection ||
        showOverheat || showRepeat || showUpdate
    val queryDigits = normalizeQuery(query).filter { it.isDigit() }
    val shownThresholds = if (queryDigits.isEmpty()) {
        settings.thresholds
    } else {
        settings.thresholds.filter { it.percent.toString().contains(queryDigits) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("সেটিংস খুঁজো — যেমন WiFi, ৮৫%") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        if (!anyVisible) {
            Text(
                "কিছু পাওয়া যায়নি — অন্য শব্দ লিখে দেখো।",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (showMode) {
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
                    // "অ্যাপ সম্পূর্ণ বন্ধ" (Part C, issue 10): stops
                    // everything — alarms, notifications, background
                    // checks — until it is switched back off. The mode
                    // above is kept, so switching back resumes it.
                    SwitchRow(
                        label = "অ্যাপ সম্পূর্ণ বন্ধ",
                        checked = settings.appFullyStopped,
                        enabled = true,
                        onChange = { viewModel.setAppFullyStopped(it) }
                    )
                    Text(
                        "চালু করলে সব ব্যাকগ্রাউন্ড কাজ বন্ধ হবে — কোনো অ্যালার্ম, " +
                            "নোটিফিকেশন বা ১৫ মিনিটের ব্যাকআপ চেক চলবে না, অ্যাপ শূন্য চার্জ খাবে। " +
                            "আবার বন্ধ করলে আগের মোডেই ফিরবে।",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (showAlarm) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Alarm", style = MaterialTheme.typography.titleMedium)
                    SwitchRow("Alarm sound", settings.alarmSound, true) { viewModel.setAlarmSound(it) }
                    SwitchRow("Vibration", settings.vibration, true) { viewModel.setVibration(it) }
                    SwitchRow("বাংলায় ভয়েসে বলো", settings.voiceAnnounce, true) {
                        viewModel.setVoiceAnnounce(it)
                    }
                    Text(
                        "থ্রেশহোল্ডে পৌঁছালে ফোন মুখে বলে দেবে — যেমন \"ব্যাটারি ৮৫ শতাংশ হয়েছে\"। " +
                            "ফোনের নিজের TextToSpeech ব্যবহার করে, ইন্টারনেট লাগে না।",
                        style = MaterialTheme.typography.labelMedium
                    )
                    OutlinedButton(
                        onClick = { viewModel.testVoice() },
                        modifier = Modifier.heightIn(min = 56.dp)
                    ) { Text("ভয়েস পরীক্ষা করো") }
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
                        },
                        modifier = Modifier.heightIn(min = 56.dp)
                    ) { Text(if (settings.alarmToneUri == null) "Choose alarm tone (system default)" else "Change alarm tone") }
                    Text(
                        "The alarm uses your phone's Alarm Volume exactly as set. " +
                            "This app never raises, lowers or changes any volume.",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (showThresholds) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Alert thresholds", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Each threshold fires once per charging cycle. " +
                            "Unplugging the charger — or dropping below the threshold — re-arms it.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    shownThresholds.forEach { threshold ->
                        ThresholdEditor(threshold = threshold, onChange = { viewModel.setThreshold(it) })
                    }
                    if (shownThresholds.isEmpty()) {
                        Text("এই %-এর কোনো থ্রেশহোল্ড নেই।", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (queryDigits.isEmpty() ||
                        settings.customPercent.toString().contains(queryDigits)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customText,
                                onValueChange = { customText = it.filter { c -> c.isDigit() }.take(3) },
                                label = { Text("Custom %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            Button(
                                onClick = {
                                    val value = customText.toIntOrNull()
                                    if (value == null) {
                                        customSaved = "একটা % লেখো (১–১০০)"
                                    } else {
                                        val saved = value.coerceIn(1, 100)
                                        viewModel.setCustomPercent(saved)
                                        customSaved = "সেভ হয়েছে — $saved% হলে অ্যালার্ম বাজবে (Smart Event Mode-এ)"
                                    }
                                },
                                modifier = Modifier.heightIn(min = 56.dp)
                            ) { Text("Save") }
                        }
                        if (customSaved != null) {
                            Text(customSaved!!, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (showRepeat) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("১০০% রিমাইন্ডার", style = MaterialTheme.typography.titleMedium)
                    SwitchRow(
                        "১০০% হলে ৫ মিনিট পর পর মনে করিয়ে দাও",
                        settings.repeatFullReminder,
                        true
                    ) { viewModel.setRepeatFullReminder(it) }
                    Text(
                        "চার্জার না খুললে ৫ মিনিট পর পর আবার অ্যালার্ম/নোটিফিকেশন আসবে। " +
                            "চার্জার খুললেই থেমে যাবে। Doze-এ কয়েক মিনিট দেরি হতে পারে।",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (showOverheat) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Overheat alert", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "ব্যাটারি ৪০°C-এর বেশি গরম হলে জানাবে। ৩৮°C-এর নিচে নামলে আবার চালু হবে।",
                        style = MaterialTheme.typography.labelMedium
                    )
                    val overheat = settings.overheat
                    SwitchRow("Enabled", overheat.enabled, true) {
                        viewModel.setOverheat(overheat.copy(enabled = it))
                    }
                    SwitchRow("Notification", overheat.notification, overheat.enabled) {
                        viewModel.setOverheat(overheat.copy(notification = it))
                    }
                    SwitchRow("Alarm sound", overheat.alarm, overheat.enabled) {
                        viewModel.setOverheat(overheat.copy(alarm = it))
                    }
                    SwitchRow("Vibration", overheat.vibration, overheat.enabled) {
                        viewModel.setOverheat(overheat.copy(vibration = it))
                    }
                }
            }
        }

        if (showConnection) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connection alerts", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Only in Smart Event Mode. WiFi alerts need the app's monitoring " +
                            "running — if Android stops the app, the 15-minute backup check " +
                            "may catch a WiFi change late.",
                        style = MaterialTheme.typography.labelMedium
                    )
                    settings.connectionAlerts
                        .filter {
                            matchesQuery(
                                query,
                                "connection", "কানেকশন", "wifi", "ওয়াইফাই", "charger", "চার্জার",
                                connectionAlertLabel(it.id).first
                            )
                        }
                        .forEach { alert ->
                            ConnectionAlertEditor(alert = alert, onChange = { viewModel.setConnectionAlert(it) })
                        }
                }
            }
        }

        if (showUpdate) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("অ্যাপ আপডেট", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "ইনস্টল করা ভার্সন: ${AppUpdater.installedVersionName(context)} " +
                            "(code ${AppUpdater.installedVersionCode(context)})",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "আপডেট চেক শুধু menarul.cc.cd থেকে ছোট একটা version.json পড়ে — " +
                            "কোনো ট্র্যাকিং বা অ্যাকাউন্ট নেই।",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Button(
                        onClick = onCheckUpdate,
                        modifier = Modifier.heightIn(min = 56.dp)
                    ) { Text("আপডেট চেক করো") }
                    if (updateCheckStatus != null) {
                        Text(updateCheckStatus, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (updateAvailable != null) {
                        Text(
                            "নতুন ভার্সন: ${updateAvailable.versionName}" +
                                if (updateAvailable.notes.isNotBlank()) "\n${updateAvailable.notes}" else "",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = onDownloadUpdate,
                            modifier = Modifier.heightIn(min = 56.dp)
                        ) { Text("ডাউনলোড ও ইনস্টল করো") }
                    }
                    when (updateDownloadState) {
                        UpdateDownloadState.Downloading -> {
                            Text("আপডেট ডাউনলোড হচ্ছে…", style = MaterialTheme.typography.bodyMedium)
                        }
                        is UpdateDownloadState.Failed -> {
                            Text(
                                updateDownloadState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        UpdateDownloadState.Idle -> {
                            // Nothing to show.
                        }
                    }
                }
            }
        }

        Button(
            onClick = { viewModel.resetSettings() },
            modifier = Modifier.heightIn(min = 56.dp)
        ) { Text("Reset settings to defaults") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.heightIn(min = 56.dp)
        ) { Text("Back to dashboard") }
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
        OutlinedButton(
            onClick = onClick,
            enabled = !selected,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(if (selected) "Active" else "Use")
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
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

/** Title + the Bengali message the alert actually shows, for one connection alert. */
private fun connectionAlertLabel(id: String): Pair<String, String> = when (id) {
    ConnectionAlertSetting.CHARGER_CONNECTED ->
        "Charger connected" to "চার্জার লাগানো হয়েছে"
    ConnectionAlertSetting.CHARGER_DISCONNECTED ->
        "Charger disconnected" to "চার্জ বন্ধ হয়ে গেছে"
    ConnectionAlertSetting.WIFI_DISCONNECTED ->
        "WiFi disconnected" to "WiFi বন্ধ হয়ে গেছে"
    ConnectionAlertSetting.WIFI_CONNECTED ->
        "WiFi connected (internet available)" to "WiFi কানেক্ট হয়েছে — ইন্টারনেট পাওয়া গেছে"
    else -> id to ""
}

@Composable
private fun ConnectionAlertEditor(alert: ConnectionAlertSetting, onChange: (ConnectionAlertSetting) -> Unit) {
    val (title, message) = connectionAlertLabel(alert.id)
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text("মেসেজ: $message", style = MaterialTheme.typography.labelMedium)
        SwitchRow("Enabled", alert.enabled, true) { onChange(alert.copy(enabled = it)) }
        SwitchRow("Notification", alert.notification, alert.enabled) {
            onChange(alert.copy(notification = it))
        }
        SwitchRow("Alarm sound", alert.alarm, alert.enabled) {
            onChange(alert.copy(alarm = it))
        }
        SwitchRow("Vibration", alert.vibration, alert.enabled) {
            onChange(alert.copy(vibration = it))
        }
    }
}
