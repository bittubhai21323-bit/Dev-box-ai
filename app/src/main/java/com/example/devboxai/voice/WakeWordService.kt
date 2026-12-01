package com.example.devboxai.voice

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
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
 * 4. DevAccessibilityService starts it whenever accessibility connects —
 *    Boss's rule: accessibility ON = mic hamesha ON.
 * 5. The recognizer loop restarts itself after every result/error, and the
 *    recognizer is recreated if it falls into a bad state.
 * 6. A watchdog checks every 15s: if the recognizer has produced no
 *    callback for 30s while it should be listening (silent stall — the
 *    usual reason the mic "band ho gaya" on vivo), it is rebuilt.
 *
 * Mic ownership is coordinated through MicCoordinator: while the chat mic
 * or a voice command is capturing, wake listening pauses and resumes
 * automatically right after — the mic never "stays off".
 *
 * One-breath commands: "Hey DevBox WhatsApp kholo" — the part after the
 * wake word is executed directly, no second utterance needed.
 */
class WakeWordService : Service() {

    private var recognizer: SpeechRecognizer? = null
    private var listening = true
    // True while a voice command is being handled — wake listening stays paused
    // so the two recognizers never fight over the microphone.
    private var wakePaused = false
    private var consecutiveErrors = 0
    @Volatile private var lastActivityMs = SystemClock.elapsedRealtime()
    @Volatile private var lastCommandActivityMs = SystemClock.elapsedRealtime()

    /** Safety: if a command/chat flow stalls, resume wake listening. */
    private val safetyCheck = object : Runnable {
        override fun run() {
            if (!wakePaused) return
            if (SystemClock.elapsedRealtime() - lastCommandActivityMs > 60_000) {
                wakePaused = false
                MicCoordinator.resumeWake()
                restart()
            } else {
                handler.postDelayed(this, 15_000)
            }
        }
    }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var manager: VoiceCommandManager
    private var audioManager: AudioManager? = null

    /**
     * Boss's report (2026-12-01): "Dev open karne ke baad YouTube open karte
     * hi YouTube ka awaz nahi aati" — the always-on recognizer loop keeps
     * grabbing the audio session, so other apps' media gets ducked/muted.
     * Fix: watch for active media playback; while anything is playing
     * (YouTube, music, even our own TTS), pause recognition so media sound
     * is normal, and resume the moment playback stops. The service itself
     * stays ON the whole time.
     */
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            val playing = !configs.isNullOrEmpty()
            if (playing == MicCoordinator.mediaPlaying) return
            MicCoordinator.mediaPlaying = playing
            if (playing) {
                try { recognizer?.cancel() } catch (_: Exception) {}
            } else {
                restart()
            }
        }
    }

    private val keywords = listOf(
        "hey devbox", "hi devbox", "ok devbox", "devbox",
        "hey jarvis", "jarvis",
        "हे देवबॉक्स", "देवबॉक्स", "हे जार्विस", "जार्विस",
        "oye devbox", "arre devbox"
    )

    /** Watchdog: rebuild the recognizer if it silently stalls. */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!listening) return
            val now = SystemClock.elapsedRealtime()
            if (!wakePaused && MicCoordinator.wakeShouldListen() &&
                now - lastActivityMs > 30_000
            ) {
                recreateRecognizer()
                restart()
            }
            handler.postDelayed(this, 15_000)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onResults(r: Bundle?) {
            lastActivityMs = SystemClock.elapsedRealtime()
            if (wakePaused) return
            consecutiveErrors = 0
            val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.joinToString(" ")?.lowercase().orEmpty()

            if (keywords.any { text.contains(it) }) {
                onWakeDetected(text)
            } else {
                restart()
            }
        }
        override fun onError(error: Int) {
            lastActivityMs = SystemClock.elapsedRealtime()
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
        override fun onReadyForSpeech(p: Bundle?) {
            lastActivityMs = SystemClock.elapsedRealtime()
        }
        override fun onBeginningOfSpeech() {
            lastActivityMs = SystemClock.elapsedRealtime()
        }
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(p: Bundle?) {
            lastActivityMs = SystemClock.elapsedRealtime()
            if (wakePaused) return
            val text = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.joinToString(" ")?.lowercase()?.trim().orEmpty()
            // Fast path: bare wake word heard — respond now, don't wait for
            // the final result. If more words follow the keyword, onResults
            // handles the full one-breath command instead.
            if (text.isNotEmpty() && keywords.any { text == it }) onWakeDetected(text)
        }
        override fun onEvent(t: Int, p: Bundle?) {}
    }

    /** Wake word heard: run the command in the same breath, or greet + listen. */
    private fun onWakeDetected(text: String) {
        if (wakePaused) return
        wakePaused = true
        lastCommandActivityMs = SystemClock.elapsedRealtime()
        MicCoordinator.pauseWake()
        try { recognizer?.cancel() } catch (_: Exception) {}
        handler.removeCallbacks(safetyCheck)
        handler.postDelayed(safetyCheck, 15_000)

        val cmd = extractCommand(text)
        if (cmd.length >= 3) {
            // "Hey DevBox WhatsApp kholo" — follow the instruction directly,
            // then keep listening so Boss can continue without the wake word
            NotificationHelper.show(this, "DevBox", "Command: $cmd")
            manager.execute(cmd) { c, res, lang ->
                lastCommandActivityMs = SystemClock.elapsedRealtime()
                NotificationHelper.show(this, "Command ($lang)", "$c → $res")
                startChat()
            }
        } else {
            NotificationHelper.show(this, "DevBox", "Boss woke up ✨")
            manager.greet { _, resp, _ ->
                NotificationHelper.show(this, "DevBox says", resp)
            }
            // Listen only after the greeting TTS has finished speaking,
            // otherwise the recognizer hears DevBox's own voice.
            waitForTtsThenListen(0)
        }
    }

    /** Continuous voice chat until Boss says "bas" or stops speaking. */
    private fun startChat() {
        manager.listenAndChat(
            onHistory = { c, res, lang ->
                lastCommandActivityMs = SystemClock.elapsedRealtime()
                NotificationHelper.show(this, "Command ($lang)", "$c → $res")
            },
            onEnd = {
                wakePaused = false
                MicCoordinator.resumeWake()
                restart()
            }
        )
    }

    /** Everything spoken after the wake word is the command. */
    private fun extractCommand(text: String): String {
        var t = text.lowercase()
        for (k in keywords.sortedByDescending { it.length }) {
            val idx = t.indexOf(k)
            if (idx >= 0) {
                t = t.substring(idx + k.length)
                break
            }
        }
        return t.trim().trim(',', ' ').trim()
    }

    /** Poll until TTS finishes (max ~6s), then start the voice chat. */
    private fun waitForTtsThenListen(tries: Int) {
        if (!wakePaused) return
        if (MicCoordinator.ttsSpeaking && tries < 20) {
            handler.postDelayed({ waitForTtsThenListen(tries + 1) }, 300)
            return
        }
        startChat()
    }

    private fun recreateRecognizer() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
        } catch (_: Exception) { null }
        lastActivityMs = SystemClock.elapsedRealtime()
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
                try {
                    recognizer?.startListening(intent)
                    lastActivityMs = SystemClock.elapsedRealtime()
                } catch (_: Exception) {}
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

        // Pause recognition while media plays (YouTube sound fix, 2026-12-01)
        try {
            audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.registerAudioPlaybackCallback(playbackCallback, handler)
            MicCoordinator.mediaPlaying =
                !(audioManager?.activePlaybackConfigurations.isNullOrEmpty())
        } catch (_: Exception) {}

        recreateRecognizer()
        restart()
        handler.postDelayed(watchdog, 15_000)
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
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(safetyCheck)
        try { audioManager?.unregisterAudioPlaybackCallback(playbackCallback) } catch (_: Exception) {}
        MicCoordinator.mediaPlaying = false
        MicCoordinator.onWakePauseChanged = null
        recognizer?.destroy()
        if (this::manager.isInitialized) manager.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
