package com.smartbattery.alert.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.smartbattery.alert.ChargeSession
import com.smartbattery.alert.toBengaliDigits
import java.util.Date

/**
 * Charging history: the last 30 finished charging sessions, newest
 * first. Each row shows the date, the start–end time, the level
 * gained, and how long the charger was plugged in.
 */
@Composable
fun HistoryScreen(
    sessions: List<ChargeSession>,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember(context) { android.text.format.DateFormat.getDateFormat(context) }
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("চার্জিং ইতিহাস", style = MaterialTheme.typography.titleLarge)
        Text(
            "শেষ ৩০টা চার্জিং সেশন — কখন চার্জ দিলে, কতক্ষণে কত % হইলো। " +
                "শুধু Smart Event Mode চালু থাকলে আর অ্যাপ বেঁচে থাকলে সেশন লেখা হয়।",
            style = MaterialTheme.typography.bodyMedium
        )
        if (sessions.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Text(
                    "এখনো কোনো সেশন লেখা হয়নি — চার্জার লাগিয়ে খুললেই এখানে আসবে।",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            sessions.forEach { session ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            dateFormat.format(Date(session.startMs)),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "${timeFormat.format(Date(session.startMs))} – ${timeFormat.format(Date(session.endMs))}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "${toBengaliDigits(session.startPercent)}% → ${toBengaliDigits(session.endPercent)}% · ${formatDuration(session.durationMin)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onClear, enabled = sessions.isNotEmpty()) { Text("ইতিহাস মুছে ফেলো") }
        OutlinedButton(onClick = onBack) { Text("ড্যাশবোর্ডে ফিরো") }
    }
}

private fun formatDuration(minutes: Long): String {
    val minBn = toBengaliDigits(minutes.toInt())
    return if (minutes < 60) {
        "$minBn মিনিট"
    } else {
        val hours = minutes / 60
        val rest = minutes % 60
        "${toBengaliDigits(hours.toInt())} ঘণ্টা ${toBengaliDigits(rest.toInt())} মিনিট"
    }
}
