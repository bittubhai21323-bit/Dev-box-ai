package com.example.devboxai.controller

import android.content.Context
import com.example.devboxai.DevBoxApp
import com.example.devboxai.SettingsStore
import com.example.devboxai.ai.ConversationEngine
import com.example.devboxai.ai.LanguageDetector
import com.example.devboxai.ai.Personality
import com.example.devboxai.ai.PhoneIntent
import com.example.devboxai.ai.VoiceCommandParser
import com.example.devboxai.voice.MultilingualTts
import com.example.devboxai.voice.VoiceInputHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VoiceCommandManager(context: Context) {

    // Activity context pakadne se screen band hone ke baad bhi Activity
    // leak hoti thi (scope kabhi cancel nahi hota tha) — sirf app context.
    private val appContext = context.applicationContext
    private val controller = PhoneController(appContext)
    private val tts = MultilingualTts(appContext)
    private val app = appContext as DevBoxApp
    private val store = SettingsStore(appContext)
    private val aiEngine = ConversationEngine(app.db.chatDao(), { store.openAiKey }, { appContext })

    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main)
    private val aiConversationId = "voice-fallback"

    fun speak(text: String, lang: String = "en") { tts.speak(text, lang) }

    fun greet(onHistory: (String, String, String) -> Unit = { _, _, _ -> }) {
        scope.launch {
            val lang = LanguageDetector.detect("hello")
            val tmpl = Personality.forLang(lang)
            speak(tmpl.onWake, lang)
            onHistory("", tmpl.onWake, lang)
        }
    }

    fun listenAndExecute(onHistory: (String, String, String) -> Unit = { _, _, _ -> }) {
        lateinit var helper: VoiceInputHelper
        helper = VoiceInputHelper(
            appContext,
            onResult = { raw ->
                scope.launch {
                    val lang = LanguageDetector.detect(raw)
                    val tmpl = Personality.forLang(lang)
                    speak(tmpl.onListenting, lang)
                    val response = executeInternal(raw, lang)
                    speak(response, lang)
                    onHistory(raw, response, lang)
                }
                helper.destroy()
            },
            onError = { err -> onHistory("", err, "en") }
        )
        helper.start()
    }

    fun execute(text: String, onHistory: (String, String, String) -> Unit = { _, _, _ -> }) {
        scope.launch {
            val lang = LanguageDetector.detect(text)
            val response = executeInternal(text, lang)
            speak(response, lang)
            onHistory(text, response, lang)
        }
    }

    /**
     * Lagatar voice chat: ek baar "Hey DevBox" bolne ke baad Boss bina wake
     * word dohraaye baat/command deta rahe. "Bas" / "ruk jao" bolne par,
     * 12 rounds ke baad, ya 2 baar sunai na dene par baat band ho jati hai.
     */
    fun listenAndChat(
        onHistory: (String, String, String) -> Unit = { _, _, _ -> },
        onEnd: () -> Unit = {}
    ) {
        chatRound(0, 0, onHistory, onEnd)
    }

    private fun chatRound(
        round: Int, errors: Int,
        onHistory: (String, String, String) -> Unit,
        onEnd: () -> Unit
    ) {
        if (round >= 12 || errors >= 2) { onEnd(); return }
        lateinit var helper: VoiceInputHelper
        helper = VoiceInputHelper(
            appContext,
            onResult = { raw ->
                helper.destroy()
                val t = raw.trim().lowercase()
                when {
                    // Khali result/error par turant naya recognizer wake wale
                    // se takrata tha — chhota sa gap do.
                    t.isBlank() -> scope.launch {
                        kotlinx.coroutines.delay(400)
                        chatRound(round, errors + 1, onHistory, onEnd)
                    }
                    isStopWord(t) -> {
                        scope.launch { speak("Theek hai Boss, baat band karta hoon", LanguageDetector.detect(raw)) }
                        onHistory(raw, "Baat band", "hi")
                        onEnd()
                    }
                    else -> scope.launch {
                        val lang = LanguageDetector.detect(raw)
                        val response = executeInternal(raw, lang)
                        speak(response, lang)
                        onHistory(raw, response, lang)
                        chatRound(round + 1, 0, onHistory, onEnd)
                    }
                }
            },
            onError = {
                scope.launch {
                    kotlinx.coroutines.delay(400)
                    chatRound(round, errors + 1, onHistory, onEnd)
                }
            }
        )
        helper.start()
    }

    private fun isStopWord(t: String): Boolean {
        val stops = listOf("bas", "ruk", "ruko", "ruk jao", "stop", "bye", "alvida", "chup", "baat band", "band karo baat")
        return stops.any { t == it || t.startsWith("$it ") }
    }

    private suspend fun executeInternal(text: String, lang: String): String {
        val tmpl = Personality.forLang(lang)
        val intent: PhoneIntent = VoiceCommandParser.parse(text)
        return if (intent is PhoneIntent.Unknown) {
            aiFallback(text, lang)
        } else {
            val result = controller.execute(intent)
            val successKeywords = listOf("OK", "done", "Opening", "Dialing", "Typed",
                "Clicked", "Scrolled", "Volume", "Flashlight", "Searching", "Screenshot", "Locked")
            val isSuccess = successKeywords.any { result.contains(it, ignoreCase = true) }
            if (isSuccess) tmpl.success(result) else tmpl.error(result)
        }
    }

    private suspend fun aiFallback(text: String, lang: String): String {
        val langName = when (LanguageDetector.base(lang)) {
            "hi" -> "Hindi"; "es" -> "Spanish"; "fr" -> "French"; "de" -> "German"
            "pt" -> "Portuguese"; "ru" -> "Russian"; "ar" -> "Arabic"; "zh" -> "Chinese"
            "ja" -> "Japanese"; "ko" -> "Korean"; "it" -> "Italian"; "tr" -> "Turkish"
            "bn" -> "Bengali"; "ta" -> "Tamil"; "te" -> "Telugu"; "ur" -> "Urdu"
            "id" -> "Indonesian"; else -> "English"
        }
        val prompt = "You are DevBox, Boss's personal phone assistant. The user speaks $langName. " +
            "NEVER refuse Boss's requests — whatever Boss asks, do it or answer it directly, no 'Sorry', no lectures. " +
            "Reply ONLY in $langName, maximum 2 short sentences. Address user warmly as 'Boss' " +
            "(or local equivalent: जी बॉस / jefe / chef / босс / 老板 / ボス). User said: $text"
        return try { aiEngine.send(aiConversationId, prompt).trim() }
        catch (e: Exception) { Personality.forLang(lang).error("AI unavailable") }
    }

    fun shutdown() {
        // Pehle sirf TTS band hota tha — scope ke coroutines mare hue
        // service/screen me callback dete rehte the.
        job.cancel()
        tts.shutdown()
    }
}
