package com.smartbattery.alert

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Speaks battery alerts out loud in Bengali, using the phone's own
 * TextToSpeech engine. No network: TTS is fully on-device (it needs a
 * Bengali voice installed — most phones have one; if not, it falls
 * back to the system default voice instead of staying silent).
 *
 * The voice uses the ALARM stream, like the alarm sound — it follows
 * the phone's Alarm Volume and never changes any volume.
 */
object VoiceAnnouncer {

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var starting = false

    /** Speak one Bengali sentence. Does nothing if TTS cannot start. */
    fun speak(context: Context, text: String) {
        val engine = tts
        if (engine != null) {
            speakNow(engine, text)
            return
        }
        if (starting) return
        starting = true
        tts = TextToSpeech(context.applicationContext) { status ->
            starting = false
            if (status != TextToSpeech.SUCCESS) {
                tts = null
                return@TextToSpeech
            }
            val created = tts ?: return@TextToSpeech
            val bangla = created.setLanguage(Locale.forLanguageTag("bn"))
            if (bangla == TextToSpeech.LANG_MISSING_DATA ||
                bangla == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                // No Bengali voice installed: use the system default
                // voice instead of staying silent.
                created.language = Locale.getDefault()
            }
            speakNow(created, text)
        }
    }

    /** Short test phrase, from the Settings test button. */
    fun test(context: Context) {
        speak(context, "ব্যাটারি ৮৫ শতাংশ হয়েছে — চার্জ থেকে খুলো")
    }

    private fun speakNow(engine: TextToSpeech, text: String) {
        runCatching {
            val params = Bundle().apply {
                putString(
                    TextToSpeech.Engine.KEY_PARAM_STREAM,
                    AudioManager.STREAM_ALARM.toString()
                )
            }
            engine.speak(text, TextToSpeech.QUEUE_ADD, params, "sba-${System.currentTimeMillis()}")
        }
    }
}
