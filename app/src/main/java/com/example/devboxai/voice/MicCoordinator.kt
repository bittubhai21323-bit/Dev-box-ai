package com.example.devboxai.voice

import java.util.concurrent.atomic.AtomicInteger

/**
 * Single source of truth for microphone ownership.
 *
 * Android allows effectively one active SpeechRecognizer at a time. Before this
 * coordinator existed, the background wake-word recognizer and the chat mic
 * recognizer fought over the mic: whichever started second got
 * ERROR_RECOGNIZER_BUSY and voice input appeared "band" (stopped) to Boss.
 *
 * Rules:
 * - Only one recognizer listens at a time. Chat/voice-command mic wins;
 *   wake-word listening pauses while it runs and resumes right after.
 * - While TTS is speaking, recognizers should not start (they would hear
 *   DevBox's own voice).
 */
object MicCoordinator {

    /** True while the chat mic or a voice command is capturing speech. */
    @Volatile var chatMicActive = false

    /**
     * Number of TTS engines currently speaking. Several TtsHelper /
     * MultilingualTts instances exist at once (chat screen, voice commands,
     * call announcer) — a plain Boolean let the first engine to finish mark
     * "not speaking" while another was still talking, so the mic started
     * mid-speech and heard DevBox's own voice. Each engine calls
     * [ttsStarted] once when it begins speaking and [ttsEnded] once when it
     * fully stops; [ttsSpeaking] is true while the count is above zero.
     */
    private val ttsCount = AtomicInteger(0)

    /** True while any DevBox TTS is speaking. */
    val ttsSpeaking: Boolean get() = ttsCount.get() > 0

    fun ttsStarted() {
        ttsCount.incrementAndGet()
    }

    fun ttsEnded() {
        val now = ttsCount.updateAndGet { if (it > 0) it - 1 else 0 }
        // Speech just finished — wake listening may resume now.
        if (now == 0) notifyWakeChanged()
    }

    /**
     * True while media (YouTube, music, etc.) is playing on the phone.
     * Boss reported (2026-12-01): after opening DevBox, YouTube sound did
     * not come — the always-on recognizer loop keeps grabbing the mic/audio
     * session and ducks other apps' media. While media plays, wake
     * listening pauses (service stays ON) and resumes when media stops.
     */
    @Volatile var mediaPlaying = false

    /** True when something explicitly asked wake listening to pause. */
    @Volatile var wakePauseRequested = false

    /** WakeWordService registers here to react to pause/resume instantly. */
    @Volatile var onWakePauseChanged: (() -> Unit)? = null

    private fun notifyWakeChanged() {
        try { onWakePauseChanged?.invoke() } catch (_: Exception) {}
    }

    fun pauseWake() {
        wakePauseRequested = true
        notifyWakeChanged()
    }

    fun resumeWake() {
        wakePauseRequested = false
        notifyWakeChanged()
    }

    /** Wake-word listening may run only when nothing else owns the mic. */
    fun wakeShouldListen(): Boolean =
        !wakePauseRequested && !chatMicActive && !mediaPlaying && !ttsSpeaking
}
