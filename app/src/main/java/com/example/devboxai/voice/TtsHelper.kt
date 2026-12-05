package com.example.devboxai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

class TtsHelper(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val tts = TextToSpeech(appContext, this)
    @Volatile private var ready = false
    @Volatile private var initFailed = false
    @Volatile private var shutdownFlag = false

    // Same fix as MultilingualTts: never silently drop speech asked for
    // before the engine finished initializing — queue and flush on ready.
    private val pending = ConcurrentLinkedQueue<String>()

    // Lambe text ke tukde queue hote hain — aakhri tukda khatm hone par hi
    // "bolna khatm" mano, warna mic beech me DevBox ki awaaz sun lega.
    // Utterance callbacks binder thread par aate hain aur speak() main
    // thread se hota hai, isliye plain counter par race hota tha (lost
    // update = flag atka ya jaldi false). Ab har utterance ki ID set me
    // rakhi jati hai; QUEUE_FLUSH se hate hue utterances ka callback aaye
    // bhi to set me na hone se koi galat decrement nahi hota.
    private val lock = Any()
    private val activeIds = mutableSetOf<String>()
    private var counted = false // MicCoordinator.ttsStarted() called for current speech
    private val idSeq = AtomicLong(0)

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    /** Called when speech finishes (done or error). May run on a binder thread. */
    @Volatile var onSpeechDone: (() -> Unit)? = null

    override fun onInit(status: Int) {
        if (shutdownFlag) return
        if (status != TextToSpeech.SUCCESS) {
            // Engine kabhi ready nahi hoga — queued speech hamesha ke liye
            // atki rehti thi. Queue saaf karo, aage ke speak() no-op rahenge.
            initFailed = true
            pending.clear()
            return
        }
        tts.language = Locale.US
        tts.setSpeechRate(0.72f) // slow, clear replies (Boss 2026-12-02: slower, clear words)
        tts.setPitch(1.15f) // madhur (sweet) voice — Boss 2026-12-05
        pickSweetVoice()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                synchronized(lock) {
                    if (!counted) {
                        counted = true
                        MicCoordinator.ttsStarted()
                    }
                }
            }
            override fun onDone(utteranceId: String?) = utteranceFinished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = utteranceFinished(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = utteranceFinished(utteranceId)
        })
        ready = true
        // Flush anything asked for while the engine was starting. Sirf pehla
        // FLUSH karega — baaki QUEUE_ADD, warna har agla pichle ko kaat dega.
        var first = true
        while (true) {
            val next = pending.poll() ?: break
            speakInternal(next, flush = first)
            first = false
        }
    }

    private fun utteranceFinished(utteranceId: String?) {
        var fireDone = false
        synchronized(lock) {
            if (utteranceId != null) activeIds.remove(utteranceId)
            if (activeIds.isEmpty() && counted) {
                counted = false
                fireDone = true
            }
        }
        if (fireDone) {
            MicCoordinator.ttsEnded()
            abandonFocus()
            try { onSpeechDone?.invoke() } catch (_: Exception) {}
        }
    }

    fun speak(text: String) {
        if (shutdownFlag || initFailed) return
        // Boss's rule: read only the message, never the emojis
        val clean = SpeechText.stripEmojis(text)
        if (clean.isBlank()) return
        if (!ready) {
            // Engine init atka rahe to queue bina seema ke na badhe
            if (pending.size < 20) pending.add(clean)
            return
        }
        speakInternal(clean, flush = true)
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

    private fun speakInternal(text: String, flush: Boolean) {
        if (shutdownFlag) return
        tts.setSpeechRate(0.72f)
        tts.setPitch(1.15f)
        requestFocus()
        // Android TTS ek baar me ~4000 characters se zyada nahi bolta — zyada
        // lamba text ERROR deta hai aur koi callback nahi aata, jis se
        // ttsSpeaking hamesha true atka rehta tha aur mic band lagta tha.
        // Isliye lambe text ko tukdon me queue karo.
        val chunks = chunkText(text)
        synchronized(lock) {
            if (flush) activeIds.clear() // FLUSH se hate utterances callback nahi denge
            if (!counted) {
                counted = true
                MicCoordinator.ttsStarted()
            }
        }
        chunks.forEachIndexed { i, chunk ->
            val mode = if (i == 0 && flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val id = "devbox_${idSeq.incrementAndGet()}"
            synchronized(lock) { activeIds.add(id) }
            val result = try {
                tts.speak(chunk, mode, null, id)
            } catch (_: Exception) {
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.ERROR) utteranceFinished(id)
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

    private fun requestFocus() {
        try {
            abandonFocus() // purani request leak na ho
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
        synchronized(lock) {
            activeIds.clear()
            if (counted) {
                counted = false
                MicCoordinator.ttsEnded()
            }
        }
        try { tts.stop() } catch (_: Exception) {}
        abandonFocus()
    }

    fun shutdown() {
        shutdownFlag = true
        stop()
        try { tts.shutdown() } catch (_: Exception) {}
    }
}
