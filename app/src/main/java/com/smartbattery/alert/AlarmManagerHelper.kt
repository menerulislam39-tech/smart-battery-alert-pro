package com.smartbattery.alert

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

    fun startAlarm(context: Context, toneUri: Uri) {
        stopAlarm()
        val mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(context, toneUri)
            isLooping = true
            setOnErrorListener { _, _, _ ->
                stopAlarm()
                true
            }
            prepare()
        }
        player = mediaPlayer
        mediaPlayer.start()
    }

    fun stopAlarm() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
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

    fun startAlarmService(context: Context, toneUriString: String?, percent: Int) {
        val intent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_START)
            .putExtra(AlarmService.EXTRA_TONE_URI, toneUriString)
            .putExtra(AlarmService.EXTRA_PERCENT, percent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopAlarmService(context: Context) {
        context.stopService(Intent(context, AlarmService::class.java))
    }
}
