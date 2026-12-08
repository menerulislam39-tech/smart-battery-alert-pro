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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartbattery.alert.ui.components.BatteryRing
import com.smartbattery.alert.ui.components.GreenButton
import com.smartbattery.alert.ui.components.GreenOutlineButton
import com.smartbattery.alert.ui.theme.SmartBatteryAlertProTheme

/**
 * Full-screen alarm screen, shown OVER the lock screen when a threshold
 * with Alarm ON fires (e.g. 85% or 100%).
 *
 * It is launched by the alarm notification's full-screen intent
 * (see [NotificationHelper.alarmNotification]) — that is the only way
 * Android lets an app appear over the lock screen. The window shows
 * the same Bengali message as the notification (EXTRA_MESSAGE) under
 * the big % — the message used to live only in the notification, so
 * once the full-screen intent fired it was never seen anywhere.
 * AlarmService only attaches the full-screen intent when it can
 * really fire (Android 14+ full-screen-intent permission AND the
 * overlay switch on); otherwise the message arrives as a
 * high-priority heads-up notification, and tapping it opens this
 * screen with the same message.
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
        /** Bengali message shown in this window (same text as the
         * notification). Without it the window showed only the title
         * + % — the message never appeared anywhere once the
         * full-screen intent fired. */
        const val EXTRA_MESSAGE = "message"
        /** Window title. Battery thresholds show "চার্জ থেকে খুলো";
         * connection alerts (charger/WiFi, low battery, overheat)
         * show their own title instead — before code 9 the window
         * never opened for those alerts at all, so their message
         * only ever lived in the notification. */
        const val EXTRA_TITLE = "title"
        /** True for connection alerts, so the snooze below re-fires
         * the same kind of alarm instead of a battery one. */
        const val EXTRA_IS_CONNECTION = "is_connection"
    }

    private var percent by mutableIntStateOf(100)
    private var message by mutableStateOf("")
    private var title by mutableStateOf("চার্জ থেকে খুলো")
    private var isConnection by mutableStateOf(false)

    /** Charger unplugged while the alarm screen is up, or the
     * notification's "বন্ধ করো" stopped the service: close the
     * screen (and stop the sound). */
    private val unplugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_DISCONNECTED ||
                intent.action == AlarmService.ACTION_ALARM_STOPPED
            ) {
                stopAndFinish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        percent = intent?.getIntExtra(EXTRA_PERCENT, 100) ?: 100
        message = intent?.getStringExtra(EXTRA_MESSAGE)
            ?: defaultMessage(percent)
        title = intent?.getStringExtra(EXTRA_TITLE) ?: "চার্জ থেকে খুলো"
        isConnection = intent?.getBooleanExtra(EXTRA_IS_CONNECTION, false) ?: false
        ContextCompat.registerReceiver(
            this, unplugReceiver,
            IntentFilter(Intent.ACTION_POWER_DISCONNECTED).apply {
                addAction(AlarmService.ACTION_ALARM_STOPPED)
            },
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
                            text = title,
                            fontSize = 44.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(24.dp))
                        BatteryRing(levelPercent = percent)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = message,
                            fontSize = 24.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(48.dp))
                        GreenButton(
                            text = "বন্ধ করো",
                            onClick = { stopAndFinish() },
                            danger = true,
                            fontSize = 28,
                            height = 72.dp
                        )
                        Spacer(Modifier.height(16.dp))
                        GreenOutlineButton(
                            text = "৫ মিনিট পরে আবার",
                            onClick = { snoozeAndFinish() },
                            fontSize = 22
                        )
                        Spacer(Modifier.height(16.dp))
                        GreenOutlineButton(
                            text = "অ্যাপ খুলো",
                            onClick = { openAppAndFinish() },
                            fontSize = 22
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        percent = intent.getIntExtra(EXTRA_PERCENT, percent)
        message = intent.getStringExtra(EXTRA_MESSAGE) ?: defaultMessage(percent)
        title = intent.getStringExtra(EXTRA_TITLE) ?: "চার্জ থেকে খুলো"
        isConnection = intent.getBooleanExtra(EXTRA_IS_CONNECTION, false)
    }

    private fun defaultMessage(percent: Int): String =
        "ব্যাটারি ${toBengaliDigits(percent)}% হয়েছে — চার্জার খুলে ফেলো"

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

    /**
     * "৫ মিনিট পরে আবার" (code 9): stop the ringing alarm first
     * (which cancels any older snooze), then schedule the SAME alarm
     * to re-ring once in 5 minutes via setAndAllowWhileIdle — the
     * payload rides in the PendingIntent extras, so it survives the
     * process dying. Battery alarms re-fire as battery alarms,
     * connection alerts as connection alerts ([isConnection]).
     */
    private fun snoozeAndFinish() {
        AlarmManagerHelper.stopAlarmCompletely(this)
        AlarmManagerHelper.scheduleSnooze(this, percent, message, title, isConnection)
        finish()
    }

    /** "অ্যাপ খুলো" (code 9): stop the alarm, open the dashboard. */
    private fun openAppAndFinish() {
        AlarmManagerHelper.stopAlarmCompletely(this)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        )
        finish()
    }
}
