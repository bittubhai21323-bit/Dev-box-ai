package com.example.devboxai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class MultilingualTts(context: Context) : TextToSpeech.OnInitListener {

    companion object {
        /** Boss wants answers slow and clear, not fast (2026-12-02: even slower, clear words). */
        const val SPEECH_RATE = 0.70f
    }

    private val appContext = context.applicationContext
    private val tts = TextToSpeech(appContext, this)
    @Volatile private var ready = false

    // Utterances requested before the engine finished initializing used to be
    // silently dropped (voice output "band" right after app start). Queue
    // them and flush as soon as the engine is ready.
    private val pending = ConcurrentLinkedQueue<Pair<String, String>>()

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    /** Called on the main thread when speech finishes (done or error). */
    @Volatile var onSpeechDone: (() -> Unit)? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.setSpeechRate(SPEECH_RATE) // slow, clear replies (Boss's preference)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = true
                }
                override fun onDone(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = false
                    abandonFocus()
                    try { onSpeechDone?.invoke() } catch (_: Exception) {}
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = false
                    abandonFocus()
                    try { onSpeechDone?.invoke() } catch (_: Exception) {}
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    MicCoordinator.ttsSpeaking = false
                    abandonFocus()
                    try { onSpeechDone?.invoke() } catch (_: Exception) {}
                }
            })
            ready = true
            // Flush anything asked for while the engine was starting
            while (true) {
                val next = pending.poll() ?: break
                speakInternal(next.first, next.second)
            }
        }
    }

    fun speak(text: String, langTag: String) {
        // Boss's rule: read only the message, never the emojis
        val clean = SpeechText.stripEmojis(text)
        if (clean.isBlank()) return
        if (!ready) {
            pending.add(clean to langTag)
            return
        }
        speakInternal(clean, langTag)
    }

    private fun speakInternal(text: String, langTag: String) {
        val locale = Locale.forLanguageTag(langTag)
        val result = tts.isLanguageAvailable(locale)
        val used = if (result >= TextToSpeech.LANG_AVAILABLE) {
            tts.language = locale; locale
        } else {
            val base = Locale(langTag.substringBefore("-"))
            if (tts.isLanguageAvailable(base) >= TextToSpeech.LANG_AVAILABLE) {
                tts.language = base; base
            } else {
                tts.language = Locale.US; Locale.US
            }
        }
        Log.d("MultilingualTts", "speak lang=$langTag used=${used.toLanguageTag()}")
        requestFocus()
        tts.setSpeechRate(SPEECH_RATE)
        MicCoordinator.ttsSpeaking = true
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ml_tts_${System.nanoTime()}")
    }

    private fun requestFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                focusRequest = req
                audioManager?.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    null, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {}
    }

    private fun abandonFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(null)
            }
        } catch (_: Exception) {}
    }

    fun stop() {
        pending.clear()
        tts.stop()
        MicCoordinator.ttsSpeaking = false
        abandonFocus()
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }
}
