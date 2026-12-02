package com.example.devboxai.voice

/**
 * Boss's rule: when DevBox reads a chat message aloud, it must read ONLY
 * the message text — never the emojis. This strips emoji/pictograph code
 * points (and their modifiers) before the text reaches TextToSpeech.
 * Devanagari ZWJ (U+200D) is deliberately kept so Hindi conjuncts stay
 * intact for the TTS engine.
 */
object SpeechText {

    fun stripEmojis(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val isEmoji = cp in 0x1F000..0x1FAFF || // emoticons, pictographs, symbols, skin tones, flags
                cp in 0x2600..0x27BF || // misc symbols & dingbats (☀ ★ ♥ ✈ etc.)
                cp in 0x2300..0x23FF || // misc technical (⌚ ⏰ ⏳ etc.)
                cp == 0xFE0F || // variation selector-16 (emoji presentation)
                cp == 0x20E3 // combining enclosing keycap (1️⃣ style)
            if (!isEmoji) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        // Collapse gaps left where emojis were removed
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
