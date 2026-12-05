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

    // Lambe text ke tukde queue hote hain — aakhri tukda khatm hone par hi
    // ttsSpeaking false karo, warna mic beech me DevBox ki awaaz sun lega.
    @Volatile private var pendingChunks = 0

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale.US
            tts.setSpeechRate(0.72f) // slow, clear replies (Boss 2026-12-02: slower, clear words)
            tts.setPitch(1.15f) // madhur (sweet) voice — Boss 2026-12-05
            pickSweetVoice()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    MicCoordinator.ttsSpeaking = true
                }
                override fun onDone(utteranceId: String?) {
                    if (pendingChunks > 0) pendingChunks--
                    if (pendingChunks == 0) MicCoordinator.ttsSpeaking = false
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (pendingChunks > 0) pendingChunks--
                    if (pendingChunks == 0) MicCoordinator.ttsSpeaking = false
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (pendingChunks > 0) pendingChunks--
                    if (pendingChunks == 0) MicCoordinator.ttsSpeaking = false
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

    // Madhur awaaz: phone me female voice mile to wahi chuno (Boss 2026-12-05).
    private fun pickSweetVoice() {
        try {
            val female = tts.voices?.firstOrNull { v ->
                v.name.contains("female", ignoreCase = true) ||
                v.name.contains("-f-", ignoreCase = true) ||
                v.name.endsWith("f", ignoreCase = true)
            }
            if (female != null) tts.voice = female
        } catch (_: Exception) {}
    }

    private fun speakInternal(text: String) {
        tts.setSpeechRate(0.72f)
        tts.setPitch(1.15f)
        // Android TTS ek baar me ~4000 characters se zyada nahi bolta — zyada
        // lamba text ERROR deta hai aur koi callback nahi aata, jis se
        // ttsSpeaking hamesha true atka rehta tha aur mic band lagta tha.
        // Isliye lambe text ko tukdon me queue karo.
        val chunks = chunkText(text)
        pendingChunks = chunks.size
        MicCoordinator.ttsSpeaking = true
        chunks.forEachIndexed { i, chunk ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = tts.speak(chunk, mode, null, "devbox_${System.nanoTime()}_$i")
            if (result == TextToSpeech.ERROR) {
                if (pendingChunks > 0) pendingChunks--
                if (pendingChunks == 0) MicCoordinator.ttsSpeaking = false
            }
        }
    }

    private fun chunkText(text: String, maxLen: Int = 3500): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val out = mutableListOf<String>()
        var rest = text
        while (rest.length > maxLen) {
            var cut = rest.lastIndexOfAny(charArrayOf('.', '।', '!', '?', '\n'), maxLen)
            if (cut < maxLen / 2) cut = rest.lastIndexOf(' ', maxLen)
            if (cut <= 0) cut = maxLen
            out.add(rest.substring(0, cut + 1).trim())
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotBlank()) out.add(rest)
        return out
    }

    fun shutdown() {
        pending.clear()
        pendingChunks = 0
        tts.stop()
        MicCoordinator.ttsSpeaking = false
        tts.shutdown()
    }
}
