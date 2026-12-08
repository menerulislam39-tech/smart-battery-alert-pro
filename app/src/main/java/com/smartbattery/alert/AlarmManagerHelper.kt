package com.smartbattery.alert

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Plays the full-battery alarm.
 *
 * The alarm ALWAYS uses AudioManager.STREAM_ALARM and NEVER changes any
 * volume: if the phone's Alarm Volume is low the alarm is low, if it is
 * high the alarm is high. Do Not Disturb is never bypassed — the alarm
 * stream follows the system's own alarm behaviour.
 */
object AlarmManagerHelper {

    @Volatile
    private var player: MediaPlayer? = null

    /** Distinct snooze request codes so the two snooze kinds never clobber each other. */
    private const val SNOOZE_REQUEST_BATTERY = 10
    private const val SNOOZE_REQUEST_CONNECTION = 11

    val isPlaying: Boolean
        get() = player?.isPlaying == true

    fun alarmToneUri(context: Context, configuredUri: String?): Uri {
        configuredUri?.let { runCatching { return Uri.parse(it) } }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: Settings.System.DEFAULT_ALARM_ALERT_URI
    }

    /** Current Alarm Volume as a fraction, for display only — never modified. */
    fun alarmVolumeFraction(context: Context): Float {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_ALARM).toFloat() / max
    }

    /**
     * Starts the alarm tone, looping, on the ALARM stream. The
     * prepare runs on a background thread: setDataSource/prepare can
     * throw (a user-picked tone file that was deleted, or its
     * permission revoked) and prepare() blocks — on the main thread
     * that was a crash in AlarmService.onStartCommand and an ANR
     * risk. A broken tone falls back to the system default alarm;
     * if even that fails, nothing plays (and nothing crashes).
     */
    fun startAlarm(context: Context, toneUri: Uri) {
        stopAlarm()
        val mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            isLooping = true
            setOnErrorListener { _, _, _ ->
                stopAlarm()
                true
            }
        }
        player = mediaPlayer
        Thread {
            val prepared = runCatching {
                mediaPlayer.setDataSource(context, toneUri)
                mediaPlayer.prepare()
            }.isSuccess || runCatching {
                mediaPlayer.reset()
                mediaPlayer.setDataSource(
                    context,
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                )
                mediaPlayer.prepare()
            }.isSuccess
            if (prepared) {
                runCatching { mediaPlayer.start() }
            } else {
                stopAlarm()
            }
        }.start()
    }

    fun stopAlarm() {
        val p = player
        player = null
        if (p == null) return
        // stop() and release() each get their own guard: if stop()
        // throws, release() must still run or the player leaks.
        runCatching { p.stop() }
        runCatching { p.release() }
    }

    fun vibrateOnce(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(400)
        }
    }

    /**
     * Starts the alarm service for a battery threshold. [message] is
     * the Bengali line shown BOTH in the notification and in the
     * floating alarm window (AlarmActivity) — the window used to show
     * only the title + %, so the message never appeared anywhere
     * once the full-screen intent fired.
     */
    fun startAlarmService(context: Context, toneUriString: String?, percent: Int, message: String) {
        val intent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_START)
            .putExtra(AlarmService.EXTRA_TONE_URI, toneUriString)
            .putExtra(AlarmService.EXTRA_PERCENT, percent)
            .putExtra(AlarmService.EXTRA_MESSAGE, message)
            .putExtra(AlarmService.EXTRA_STOP_ON_UNPLUG, true)
        startServiceSafely(context, intent) {
            // Background start refused (Android 12+): at least show the
            // message as a high-priority notification.
            NotificationHelper.showBatteryNotification(
                context, "ব্যাটারি ${toBengaliDigits(percent)}%", message
            )
        }
    }

    /**
     * Starts the alarm service for a connection alert (charger/WiFi).
     * Same ringing as a battery alarm, and (code 9) the same floating
     * window: AlarmService attaches the full-screen intent when it
     * can really fire, otherwise the notification is a high-priority
     * heads-up whose tap opens AlarmActivity with the same title/text.
     */
    fun startConnectionAlarmService(
        context: Context,
        toneUriString: String?,
        title: String,
        text: String,
        /** Current battery % for the floating window's ring (-1 = unknown, shows "—"). */
        percent: Int = -1
    ) {
        val intent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_START)
            .putExtra(AlarmService.EXTRA_TONE_URI, toneUriString)
            .putExtra(AlarmService.EXTRA_SHOW_FULLSCREEN, false)
            .putExtra(AlarmService.EXTRA_STOP_ON_UNPLUG, false)
            .putExtra(AlarmService.EXTRA_TITLE, title)
            .putExtra(AlarmService.EXTRA_TEXT, text)
            .putExtra(AlarmService.EXTRA_PERCENT, percent)
        startServiceSafely(context, intent) {
            NotificationHelper.showBatteryNotification(context, title, text)
        }
    }

    /**
     * Foreground-service start, guarded: Android 12+ throws
     * ForegroundServiceStartNotAllowedException when the app starts
     * one from the background (e.g. the phone locked overnight at
     * 100%) — without this catch the alarm would crash instead of
     * ringing, and the failure would only show up in a night-time
     * test, never with the app open. [onRefused] runs instead.
     */
    private fun startServiceSafely(context: Context, intent: Intent, onRefused: () -> Unit) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (_: Exception) {
            runCatching { onRefused() }
        }
    }

    fun stopAlarmService(context: Context) {
        context.stopService(Intent(context, AlarmService::class.java))
    }

    /**
     * Stops the ringing tone AND the foreground service together — the
     * single "stop the alarm" action. Used by the alarm screen's
     * "বন্ধ করো" button (and its unplug receiver), so the sound can
     * never keep ringing after the screen is gone.
     */
    fun stopAlarmCompletely(context: Context) {
        stopAlarm()
        stopAlarmService(context)
        // A stopped alarm must not ring again: cancel any pending
        // snooze too. Callers that SNOOZE schedule AFTER this call.
        cancelSnooze(context, isConnection = false)
        cancelSnooze(context, isConnection = true)
    }

    /**
     * Repeats the 100% reminder every 5 minutes while the charger stays
     * plugged in. Uses setAndAllowWhileIdle (no exact-alarm permission
     * needed) — in Doze it may arrive a few minutes late, never early.
     * Each firing re-schedules itself; unplugging cancels the chain
     * (see BatteryAlertReceiver).
     */
    fun scheduleFullReminder(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = fullReminderPendingIntent(context)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 5 * 60 * 1000L,
            pending
        )
    }

    fun cancelFullReminder(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = fullReminderPendingIntent(context)
        alarmManager.cancel(pending)
        pending.cancel()
    }

    /** True when a 100% reminder is already pending — so the
        process-death recovery in the engine never resets the 5-minute
        cadence by re-scheduling on every battery reading. */
    fun isFullReminderScheduled(context: Context): Boolean {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_FULL_REMINDER)
        val existing = PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        return existing != null
    }

    private fun fullReminderPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_FULL_REMINDER)
        return PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Distinct request code for the 15-minute charging check chain. */
    private const val BATTERY_CHECK_REQUEST = 12

    /**
     * 15-minute charging check (code 12): while the charger is in, check
     * the battery every 15 minutes — the Telegram-style replacement for
     * the always-on monitor service (no persistent process, no ongoing
     * notification; only Autostart + No restrictions are needed for the
     * system to deliver the receiver + alarm after a swipe-away).
     *
     * Uses setAndAllowWhileIdle (no exact-alarm permission needed — it is
     * an inexact method). Timing, verified 2026-12-08 against the AOSP
     * docs: Doze never engages while the device is plugged into a
     * charger, so the chain fires on time while charging; and 15 minutes
     * is longer than the ~9-minute minimum between allow-while-idle
     * alarms, which applies only while the device is idle / in Doze
     * anyway. Worst case the 100% alarm is up to ~15 minutes late (see
     * CHANGELOG, code 12). One-shot + re-schedule each firing (not
     * setRepeating): unplug cancels the pending one and the chain stops
     * cleanly. The 5-minute 100% repeat reminder is a SEPARATE chain
     * (scheduleFullReminder) and is unchanged.
     */
    fun scheduleBatteryCheck(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = batteryCheckPendingIntent(context)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 15 * 60 * 1000L,
            pending
        )
    }

    fun cancelBatteryCheck(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = batteryCheckPendingIntent(context)
        alarmManager.cancel(pending)
        pending.cancel()
    }

    /** True when a charging check is already pending — so plug/boot/
     * app-open re-seeding never resets the 15-minute cadence. */
    fun isBatteryCheckScheduled(context: Context): Boolean {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_BATTERY_CHECK)
        val existing = PendingIntent.getBroadcast(
            context, BATTERY_CHECK_REQUEST, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        return existing != null
    }

    private fun batteryCheckPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_BATTERY_CHECK)
        return PendingIntent.getBroadcast(
            context, BATTERY_CHECK_REQUEST, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Snooze ("৫ মিনিট পরে আবার"): re-ring the SAME alarm once, 5
     * minutes later, with the same % / message / title. Uses
     * setAndAllowWhileIdle (no exact-alarm permission needed) — in
     * Doze it may arrive a few minutes late, never early. The
     * payload rides in the PendingIntent extras, so it survives the
     * process dying. Battery and connection alarms get different
     * request codes, so cancelling one never cancels the other.
     */
    fun scheduleSnooze(
        context: Context,
        percent: Int,
        message: String,
        title: String,
        isConnection: Boolean
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = snoozePendingIntent(context, percent, message, title, isConnection)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + 5 * 60 * 1000L,
            pending
        )
    }

    /** Cancels a pending snooze. Called when the user presses "বন্ধ
     * করো" (a stopped alarm must not ring again) and when the
     * charger is unplugged (a battery snooze's job is done). Callers
     * that SNOOZE must schedule AFTER stopping — stopAlarmCompletely
     * cancels the snooze first. */
    fun cancelSnooze(context: Context, isConnection: Boolean) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = snoozePendingIntent(context, 0, "", "", isConnection)
        alarmManager.cancel(pending)
        pending.cancel()
    }

    /** True when a snooze of this kind is already pending. */
    fun isSnoozeScheduled(context: Context, isConnection: Boolean): Boolean {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_SNOOZE)
        val existing = PendingIntent.getBroadcast(
            context,
            if (isConnection) SNOOZE_REQUEST_CONNECTION else SNOOZE_REQUEST_BATTERY,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        return existing != null
    }

    private fun snoozePendingIntent(
        context: Context,
        percent: Int,
        message: String,
        title: String,
        isConnection: Boolean
    ): PendingIntent {
        val intent = Intent(context, BatteryAlertReceiver::class.java)
            .setAction(BatteryAlertReceiver.ACTION_SNOOZE)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_PERCENT, percent)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_MESSAGE, message)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_TITLE, title)
            .putExtra(BatteryAlertReceiver.EXTRA_SNOOZE_IS_CONNECTION, isConnection)
        return PendingIntent.getBroadcast(
            context,
            if (isConnection) SNOOZE_REQUEST_CONNECTION else SNOOZE_REQUEST_BATTERY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}