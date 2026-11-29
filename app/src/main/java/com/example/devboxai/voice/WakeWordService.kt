package com.example.devboxai.voice

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.devboxai.NotificationHelper
import com.example.devboxai.controller.VoiceCommandManager

/**
 * Always-on, silent background wake-word listening (Boss's requirement:
 * "mic backend me shanti se on rahe" — the mic stays ON quietly in the
 * background and never switches off).
 *
 * Persistence layers:
 * 1. Foreground service (mic type) + START_STICKY — Android restarts it.
 * 2. onTaskRemoved schedules an immediate restart (vivo kills services
 *    when the app is swiped away from recents).
 * 3. BootReceiver restarts it after reboot.
 * 4. The recognizer loop restarts itself after every result/error, and the
 *    recognizer is recreated if it falls into a bad state.
 *
 * Mic ownership is coordinated through MicCoordinator: while the chat mic
 * or a voice command is capturing, wake listening pauses and resumes
 * automatically right after — the mic never "stays off".
 */
class WakeWordService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private var listening = true
    // True while a voice command is being handled — wake listening stays paused
    // so the two recognizers never fight over the microphone.
    private var wakePaused = false
    private var consecutiveErrors = 0
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var manager: VoiceCommandManager

    private val keywords = listOf(
        "hey devbox", "hi devbox", "ok devbox", "devbox",
        "hey jarvis", "jarvis",
        "हे देवबॉक्स", "देवबॉक्स", "हे जार्विस", "जार्विस",
        "oye devbox", "arre devbox"
    )

    private val listener = object : RecognitionListener {
        override fun onResults(r: Bundle?) {
            consecutiveErrors = 0
            val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.joinToString(" ")?.lowercase().orEmpty()

            if (keywords.any { text.contains(it) }) {
                // Pause wake listening while the command runs — one mic user at a time
                wakePaused = true
                MicCoordinator.pauseWake()
                try { recognizer?.cancel() } catch (_: Exception) {}
                NotificationHelper.show(this@WakeWordService, "DevBox", "Boss woke up ✨")
                manager.greet { _, resp, _ ->
                    NotificationHelper.show(this@WakeWordService, "DevBox says", resp)
                }
                // Listen only after the greeting TTS has finished speaking,
                // otherwise the recognizer hears DevBox's own voice.
                waitForTtsThenListen(0)
                // Safety: never stay paused forever if the command flow stalls
                handler.postDelayed({
                    if (wakePaused) {
                        wakePaused = false
                        MicCoordinator.resumeWake()
                        restart()
                    }
                }, 45_000)
            } else {
                restart()
            }
        }
        override fun onError(error: Int) {
            if (wakePaused) return
            consecutiveErrors++
            if (consecutiveErrors >= 6) {
                // Recognizer is stuck in a bad state — rebuild it cleanly
                consecutiveErrors = 0
                recreateRecognizer()
                handler.postDelayed({ restart() }, 1000)
                return
            }
            // ERROR_RECOGNIZER_BUSY=8, ERROR_CLIENT=5 need a longer backoff
            val delay = if (error == 8 || error == 5) 2000L else 800L
            handler.postDelayed({ restart() }, delay)
        }
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(p: Bundle?) {}
        override fun onEvent(t: Int, p: Bundle?) {}
    }

    /** Poll until TTS finishes (max ~6s), then run the command listener. */
    private fun waitForTtsThenListen(tries: Int) {
        if (!wakePaused) return
        if (MicCoordinator.ttsSpeaking && tries < 20) {
            handler.postDelayed({ waitForTtsThenListen(tries + 1) }, 300)
            return
        }
        manager.listenAndExecute { cmd, res, lang ->
            NotificationHelper.show(this@WakeWordService,
                "Command ($lang)", "$cmd → $res")
            // Command done — resume wake listening
            wakePaused = false
            MicCoordinator.resumeWake()
            restart()
        }
    }

    private fun recreateRecognizer() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
        } catch (_: Exception) { null }
    }

    private fun restart() {
        if (!listening || wakePaused) return
        if (!MicCoordinator.wakeShouldListen()) return
        if (recognizer == null) recreateRecognizer()
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            recognizer?.cancel()
            // cancel() is async — give it a moment before starting again
            handler.postDelayed({
                if (!listening || wakePaused) return@postDelayed
                if (!MicCoordinator.wakeShouldListen()) return@postDelayed
                try { recognizer?.startListening(intent) } catch (_: Exception) {}
            }, 350)
        } catch (_: Exception) {}
    }

    override fun onCreate() {
        super.onCreate()
        manager = VoiceCommandManager(this)
        NotificationHelper.createChannel(this)
        val notif: Notification = Notification.Builder(this, NotificationHelper.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("DevBox is listening")
            .setContentText("Say \"Hey DevBox\" — I'll reply in your language")
            .setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(200, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(200, notif)
            }
        } catch (_: Exception) {
            // Mic-type FGS can throw if RECORD_AUDIO is not granted yet — fall back
            try { startForeground(200, notif) } catch (_: Exception) {}
        }

        // React instantly when the chat mic takes/releases the microphone
        MicCoordinator.onWakePauseChanged = {
            if (MicCoordinator.wakeShouldListen()) {
                restart()
            } else {
                try { recognizer?.cancel() } catch (_: Exception) {}
            }
        }

        recreateRecognizer()
        restart()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // If the system restarted us, make sure listening is actually running
        if (listening && !wakePaused) restart()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Boss swiped the app away — bring the silent background mic right back
        try {
            val restartIntent = Intent(applicationContext, WakeWordService::class.java)
            val pi = PendingIntent.getService(
                applicationContext, 201, restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 1000, pi
            )
        } catch (_: Exception) {}
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        listening = false
        MicCoordinator.onWakePauseChanged = null
        recognizer?.destroy()
        if (this::manager.isInitialized) manager.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
