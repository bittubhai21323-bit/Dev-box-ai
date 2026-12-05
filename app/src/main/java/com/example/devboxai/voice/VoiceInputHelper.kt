package com.example.devboxai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class VoiceInputHelper(
    context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit = {}
) {
    // Activity context pakadne se recognizer ke jeevan bhar Activity leak
    // hoti thi — sirf application context rakho.
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var retriedBusy = false
    @Volatile private var finished = false

    fun start() {
        // SpeechRecognizer sirf main thread par banta/chalta hai
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { start() }
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Speech recognition unavailable"); return
        }
        // Take the mic: pause background wake-word listening so the two
        // recognizers never fight (that fight made voice input fail with
        // "recognizer busy" and look switched off).
        MicCoordinator.chatMicActive = true
        MicCoordinator.pauseWake()
        startInternal(0)
    }

    private fun startInternal(tries: Int) {
        if (finished) return
        // Never listen while DevBox itself is speaking — wait for TTS to end.
        // Pehle ye loop bina seema ke chalta tha: ttsSpeaking kabhi atka to
        // caller hamesha ke liye latka rehta tha. ~12s baad error de do.
        if (MicCoordinator.ttsSpeaking) {
            if (tries >= 40) {
                finish()
                onError("Voice error: TTS busy")
                return
            }
            handler.postDelayed({ startInternal(tries + 1) }, 300)
            return
        }
        recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) {
                    val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    finish()
                    onResult(text)
                }
                override fun onError(error: Int) {
                    // ERROR_RECOGNIZER_BUSY (8): the wake recognizer may still
                    // be releasing the mic — retry once shortly after.
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && !retriedBusy && !finished) {
                        retriedBusy = true
                        try { recognizer?.destroy() } catch (_: Exception) {}
                        recognizer = null
                        handler.postDelayed({ startInternal(0) }, 700)
                        return
                    }
                    finish()
                    onError("Voice error: $error")
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            }
            try {
                startListening(intent)
            } catch (e: Exception) {
                finish()
                onError("Voice error: ${e.message}")
            }
        }
    }

    private fun finish() {
        if (finished) return
        finished = true
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        // Hand the mic back to wake-word listening
        MicCoordinator.chatMicActive = false
        MicCoordinator.resumeWake()
    }

    fun destroy() {
        // Recognizer ke methods main thread ke bahar crash kar sakte hain
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { finish() }
        } else {
            finish()
        }
    }
}
