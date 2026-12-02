package com.example.devboxai.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

class TtsHelper(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false

    // Same fix as MultilingualTts: never silently drop speech asked for
    // before the engine finished initializing — queue and flush on ready.
    private val pending = ConcurrentLinkedQueue<String>()

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            tts.setSpeechRate(0.70f) // slow, clear replies (Boss 2026-12-02: slower, clear words)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = true
                }
                override fun onDone(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = false
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = false
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    MicCoordinator.ttsSpeaking = false
                }
            })
            ready = true
            while (true) {
                val next = pending.poll() ?: break
                speakInternal(next)
            }
        }
    }

    fun speak(text: String) {
        // Boss's rule: read only the message, never the emojis
        val clean = SpeechText.stripEmojis(text)
        if (clean.isBlank()) return
        if (!ready) {
            pending.add(clean)
            return
        }
        speakInternal(clean)
    }

    private fun speakInternal(text: String) {
        tts.setSpeechRate(0.70f)
        MicCoordinator.ttsSpeaking = true
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "devbox_${System.nanoTime()}")
    }

    fun shutdown() {
        pending.clear()
        tts.stop()
        MicCoordinator.ttsSpeaking = false
        tts.shutdown()
    }
}
