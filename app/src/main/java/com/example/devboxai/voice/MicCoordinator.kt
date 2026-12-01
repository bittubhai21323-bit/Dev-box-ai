package com.example.devboxai.voice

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

    /** True while any DevBox TTS is speaking. */
    @Volatile var ttsSpeaking = false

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

    fun pauseWake() {
        wakePauseRequested = true
        try { onWakePauseChanged?.invoke() } catch (_: Exception) {}
    }

    fun resumeWake() {
        wakePauseRequested = false
        try { onWakePauseChanged?.invoke() } catch (_: Exception) {}
    }

    /** Wake-word listening may run only when nothing else owns the mic. */
    fun wakeShouldListen(): Boolean = !wakePauseRequested && !chatMicActive && !mediaPlaying
}
