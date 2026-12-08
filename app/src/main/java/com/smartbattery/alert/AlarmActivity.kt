package com.smartbattery.alert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartbattery.alert.ui.theme.DangerRed
import com.smartbattery.alert.ui.theme.SmartBatteryAlertProTheme

/**
 * Full-screen alarm screen, shown OVER the lock screen when a threshold
 * with Alarm ON fires (e.g. 85% or 100%).
 *
 * It is launched by the alarm notification's full-screen intent
 * (see [NotificationHelper.alarmNotification]) — that is the only way
 * Android lets an app appear over the lock screen. If the system does
 * not grant the full-screen intent (Android 14+ lets the user turn it
 * off), the same notification still arrives as a high-priority heads-up
 * notification, and tapping it opens this screen.
 *
 * The screen itself uses [setShowWhenLocked] + [setTurnScreenOn] so it
 * stays visible on the lock screen, and FLAG_KEEP_SCREEN_ON so the
 * display does not sleep while the alarm rings. Back press stops the
 * alarm too — the alarm must never keep ringing with no way to stop it.
 *
 * Stopping the alarm, every path:
 * - the big red "বন্ধ করো" button below (always visible on this screen),
 * - the Back button,
 * - the "বন্ধ করো" action on the alarm notification (works even when
 *   this screen never appeared),
 * - unplugging the charger — this screen listens for
 *   ACTION_POWER_DISCONNECTED itself and closes (the AlarmService
 *   stops the sound the same way), because unplugging is exactly what
 *   the alarm asks for.
 */
class AlarmActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PERCENT = "percent"
    }

    private var percent by mutableIntStateOf(100)

    /** Charger unplugged while the alarm screen is up: close the screen (and stop the sound). */
    private val unplugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_DISCONNECTED) {
                stopAndFinish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        percent = intent?.getIntExtra(EXTRA_PERCENT, 100) ?: 100
        ContextCompat.registerReceiver(
            this, unplugReceiver,
            IntentFilter(Intent.ACTION_POWER_DISCONNECTED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                stopAndFinish()
            }
        })
        setContent {
            SmartBatteryAlertProTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "চার্জ থেকে খুলো",
                            fontSize = 44.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(24.dp))
                        Text(
                            text = "${toBengaliDigits(percent)}%",
                            fontSize = 96.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(48.dp))
                        Button(
                            onClick = { stopAndFinish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                        ) {
                            Text("বন্ধ করো", fontSize = 28.sp)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        percent = intent.getIntExtra(EXTRA_PERCENT, percent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unplugReceiver) }
        // Safety net: if this screen is going away for good (any finish
        // path, not a rotation), the sound must not keep ringing behind
        // it. Config changes do not finish the activity, so a rotation
        // never stops the alarm by accident.
        if (isFinishing) {
            AlarmManagerHelper.stopAlarm()
        }
        super.onDestroy()
    }

    private fun stopAndFinish() {
        AlarmManagerHelper.stopAlarmCompletely(this)
        finish()
    }
}
