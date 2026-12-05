package com.example.devboxai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class SettingsStore(context: Context) {

    // Encrypted prefs can throw on some devices (Keystore issues) — never let that crash the app.
    // Security (2026-12-05): fallback plain prefs me license state edit ho sakta hai,
    // isliye LicenseManager isEncrypted=false par offline grace nahi deta.
    //
    // Bug fix (audit 2026-12-05): pehle har SettingsStore(context) naya
    // EncryptedSharedPreferences.create() chalata tha. Keystore kabhi-kabhi
    // transient fail hota hai — tab ek instance encrypted file ("devbox_secure")
    // aur dusra plain fallback file ("devbox_secure_fallback") use kar leta tha,
    // aur license key / settings dono files me bikhre padte the (data "gayab"
    // lagta tha). Ab prefs ek hi baar banta hai aur sab instances wahi share
    // karte hain. Saath hi har read try/catch me hai: keystore key invalid
    // hone par decryption exception app ko crash nahi karega, default milega.
    private val prefs: SharedPreferences = sharedPrefs(context)

    val isEncrypted: Boolean = prefs === encryptedInstance

    private fun safeString(key: String, def: String): String =
        try { prefs.getString(key, def) ?: def } catch (_: Exception) { def }

    private fun safeLong(key: String, def: Long): Long =
        try { prefs.getLong(key, def) } catch (_: Exception) { def }

    private fun safeBoolean(key: String, def: Boolean): Boolean =
        try { prefs.getBoolean(key, def) } catch (_: Exception) { def }

    var openAiKey: String
        get() = safeString("openai_key", "")
        set(v) { prefs.edit().putString("openai_key", v).apply() }

    var githubToken: String
        get() = safeString("github_token", "")
        set(v) { prefs.edit().putString("github_token", v).apply() }

    var preferredLang: String
        get() = safeString("preferred_lang", "")
        set(v) { prefs.edit().putString("preferred_lang", v).apply() }

    var personality: String
        get() = safeString("personality", "boss")
        set(v) { prefs.edit().putString("personality", v).apply() }

    var backupPassword: String
        get() = safeString("backup_password", "")
        set(v) { prefs.edit().putString("backup_password", v).apply() }

    // Boss rule (2026-12-04): chat save rahe — app band karke kholne par bhi
    // wahi purani chat khule, nayi blank chat nahi.
    var chatConversationId: String
        get() = safeString("chat_conversation_id", "")
        set(v) { prefs.edit().putString("chat_conversation_id", v).apply() }

    // Call auto-answer: default OFF — Boss Settings ya voice command se ON kare
    var autoAnswerCalls: Boolean
        get() = safeBoolean("auto_answer_calls", false)
        set(v) { prefs.edit().putBoolean("auto_answer_calls", v).apply() }

    // License system (Boss, 2026-12-05): buyer ki key + last server check + expiry.
    var licenseKey: String
        get() = safeString("license_key", "")
        set(v) { prefs.edit().putString("license_key", v).apply() }

    var licenseLastCheck: Long
        get() = safeLong("license_last_check", 0L)
        set(v) { prefs.edit().putLong("license_last_check", v).apply() }

    var licenseExpiry: Long
        get() = safeLong("license_expiry", 0L)
        set(v) { prefs.edit().putLong("license_expiry", v).apply() }

    // Security (2026-12-05): clock-rollback se expiry bypass rokne ke liye
    // monotonic anchors — sabse bada dekha gaya wall time + elapsedRealtime anchor.
    var licenseMaxWallSeen: Long
        get() = safeLong("license_max_wall_seen", 0L)
        set(v) { prefs.edit().putLong("license_max_wall_seen", v).apply() }

    var licenseWallAnchor: Long
        get() = safeLong("license_wall_anchor", 0L)
        set(v) { prefs.edit().putLong("license_wall_anchor", v).apply() }

    var licenseElapsedAnchor: Long
        get() = safeLong("license_elapsed_anchor", 0L)
        set(v) { prefs.edit().putLong("license_elapsed_anchor", v).apply() }

    // Security (2026-12-05): Remote Config se dekha gaya sabse bada min_version_code,
    // taaki offline/fetch-fail par purani version block bypass na ho.
    var minVersionCodeSeen: Long
        get() = safeLong("min_version_code_seen", 0L)
        set(v) { prefs.edit().putLong("min_version_code_seen", v).apply() }

    // Bug fix (audit 2026-12-05): server se last verify par mila asli app
    // certificate hash — offline quick check me bhi modified APK pakda jaye.
    var licenseCertSha256: String
        get() = safeString("license_cert_sha256", "")
        set(v) { prefs.edit().putString("license_cert_sha256", v).apply() }

    // Bug fix (audit 2026-12-05): ANDROID_ID na mile / kharab value aaye to
    // license device-binding ke liye persistent random UUID yahan rehta hai.
    var licenseDeviceUuid: String
        get() = safeString("license_device_uuid", "")
        set(v) { prefs.edit().putString("license_device_uuid", v).apply() }

    companion object {
        @Volatile private var cachedPrefs: SharedPreferences? = null
        @Volatile private var encryptedInstance: SharedPreferences? = null

        private fun sharedPrefs(context: Context): SharedPreferences =
            cachedPrefs ?: synchronized(this) {
                cachedPrefs ?: run {
                    val appCtx = context.applicationContext
                    val enc = try {
                        EncryptedSharedPreferences.create(
                            appCtx, "devbox_secure",
                            MasterKey.Builder(appCtx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                        )
                    } catch (_: Exception) {
                        null
                    }
                    encryptedInstance = enc
                    (enc ?: appCtx.getSharedPreferences("devbox_secure_fallback", Context.MODE_PRIVATE))
                        .also { cachedPrefs = it }
                }
            }
    }
}
