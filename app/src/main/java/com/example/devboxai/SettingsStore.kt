package com.example.devboxai

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SettingsStore(context: Context) {

    // Encrypted prefs can throw on some devices (Keystore issues) — never let that crash the app.
    private val prefs: android.content.SharedPreferences = try {
        EncryptedSharedPreferences.create(
            context, "devbox_secure",
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences("devbox_secure_fallback", Context.MODE_PRIVATE)
    }

    var openAiKey: String
        get() = prefs.getString("openai_key", "") ?: ""
        set(v) { prefs.edit().putString("openai_key", v).apply() }

    var githubToken: String
        get() = prefs.getString("github_token", "") ?: ""
        set(v) { prefs.edit().putString("github_token", v).apply() }

    var preferredLang: String
        get() = prefs.getString("preferred_lang", "") ?: ""
        set(v) { prefs.edit().putString("preferred_lang", v).apply() }

    var personality: String
        get() = prefs.getString("personality", "boss") ?: "boss"
        set(v) { prefs.edit().putString("personality", v).apply() }

    var backupPassword: String
        get() = prefs.getString("backup_password", "") ?: ""
        set(v) { prefs.edit().putString("backup_password", v).apply() }

    // Boss rule (2026-12-04): chat save rahe — app band karke kholne par bhi
    // wahi purani chat khule, nayi blank chat nahi.
    var chatConversationId: String
        get() = prefs.getString("chat_conversation_id", "") ?: ""
        set(v) { prefs.edit().putString("chat_conversation_id", v).apply() }

    // Call auto-answer: default OFF — Boss Settings ya voice command se ON kare
    var autoAnswerCalls: Boolean
        get() = prefs.getBoolean("auto_answer_calls", false)
        set(v) { prefs.edit().putBoolean("auto_answer_calls", v).apply() }

    // License system (Boss, 2026-12-05): buyer ki key + last server check + expiry.
    var licenseKey: String
        get() = prefs.getString("license_key", "") ?: ""
        set(v) { prefs.edit().putString("license_key", v).apply() }

    var licenseLastCheck: Long
        get() = prefs.getLong("license_last_check", 0L)
        set(v) { prefs.edit().putLong("license_last_check", v).apply() }

    var licenseExpiry: Long
        get() = prefs.getLong("license_expiry", 0L)
        set(v) { prefs.edit().putLong("license_expiry", v).apply() }
}
