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
import java.util.concurrent.atomic.AtomicLong

class MultilingualTts(context: Context) : TextToSpeech.OnInitListener {

    companion object {
        /** Boss wants answers slow and clear, not fast (2026-12-02: even slower, clear words). */
        const val SPEECH_RATE = 0.72f
        /** Madhur (sweet) voice pitch — Boss 2026-12-05. */
        const val SWEET_PITCH = 1.15f
    }

    private val appContext = context.applicationContext
    private val tts = TextToSpeech(appContext, this)
    @Volatile private var ready = false
    @Volatile private var initFailed = false
    @Volatile private var shutdownFlag = false

    // Utterances requested before the engine finished initializing used to be
    // silently dropped (voice output "band" right after app start). Queue
    // them and flush as soon as the engine is ready.
    private val pending = ConcurrentLinkedQueue<Pair<String, String>>()

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    /** Called when speech finishes (done or error). May run on a binder thread. */
    @Volatile var onSpeechDone: (() -> Unit)? = null

    // Lambe text ke tukde queue hote hain — onDone har tukde par aata hai,
    // isliye aakhri tukda khatm hone par hi "bolna khatm" mano.
    // Utterance callbacks binder thread par aate hain aur speak() main
    // thread se hota hai, isliye plain counter par race hota tha (lost
    // update = flag atka ya jaldi false). Ab har utterance ki ID set me
    // rakhi jati hai; QUEUE_FLUSH se hate hue utterances ka callback aaye
    // bhi to set me na hone se koi galat decrement nahi hota.
    private val lock = Any()
    private val activeIds = mutableSetOf<String>()
    private var counted = false // MicCoordinator.ttsStarted() called for current speech
    private val idSeq = AtomicLong(0)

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

    override fun onInit(status: Int) {
        if (shutdownFlag) return
        if (status != TextToSpeech.SUCCESS) {
            // Engine kabhi ready nahi hoga — queued speech hamesha ke liye
            // atki rehti thi. Queue saaf karo, aage ke speak() no-op rahenge.
            initFailed = true
            pending.clear()
            return
        }
        tts.setSpeechRate(SPEECH_RATE) // slow, clear replies (Boss's preference)
        tts.setPitch(SWEET_PITCH) // madhur voice (Boss 2026-12-05)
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
            speakInternal(next.first, next.second, flush = first)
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

    fun speak(text: String, langTag: String) {
        if (shutdownFlag || initFailed) return
        // Boss's rule: read only the message, never the emojis
        val clean = SpeechText.stripEmojis(text)
        if (clean.isBlank()) return
        if (!ready) {
            // Engine init atka rahe to queue bina seema ke na badhe
            if (pending.size < 20) pending.add(clean to langTag)
            return
        }
        speakInternal(clean, langTag, flush = true)
    }

    private fun speakInternal(text: String, langTag: String, flush: Boolean) {
        if (shutdownFlag) return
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
        tts.setPitch(SWEET_PITCH)
        // Android TTS ~4000 characters se zyada text par ERROR deta hai aur
        // callback nahi aata — ttsSpeaking atka rehta tha, mic kabhi start
        // nahi hota tha. Lambe text ko tukdon me queue karo, aur ERROR par
        // flag reset karke onSpeechDone bhi chalao.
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
            val id = "ml_tts_${idSeq.incrementAndGet()}"
            synchronized(lock) { activeIds.add(id) }
            val speakResult = try {
                tts.speak(chunk, mode, null, id)
            } catch (_: Exception) {
                TextToSpeech.ERROR
            }
            if (speakResult == TextToSpeech.ERROR) utteranceFinished(id)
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
