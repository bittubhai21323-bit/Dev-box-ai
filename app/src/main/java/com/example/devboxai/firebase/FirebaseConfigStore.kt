package com.example.devboxai.firebase

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class FirebaseConfigStore(context: Context) {

    // Encrypted prefs can throw on some devices (Keystore issues) — never let that crash the app.
    // Bug fix (audit 2026-12-05): prefs ab ek hi baar banta hai (companion cache) —
    // pehle har instance naya EncryptedSharedPreferences.create() chalata tha aur
    // transient Keystore fail par data encrypted/plain dono files me bikhar jata tha.
    // Reads bhi try/catch me hain taaki decryption fail par app crash na ho.
    private val prefs: SharedPreferences = sharedPrefs(context)

    private fun safeString(key: String): String =
        try { prefs.getString(key, "").orEmpty() } catch (_: Exception) { "" }

    private fun safeBoolean(key: String, def: Boolean): Boolean =
        try { prefs.getBoolean(key, def) } catch (_: Exception) { def }

    /**
     * Bug fix (audit 2026-12-05): pehle ye sirf user-saved creds par true hota
     * tha, jabki load() fresh install par built-in DEFAULT_CREDS deta hai.
     * DevBoxApp isi check par Firebase init skip kar deta tha — buyer ke fresh
     * install par Remote Config / FCM / remote commands kabhi start hi nahi
     * hote the. Ab "configured" matlab: usable creds maujud hain (user ke
     * saved ya built-in default). Sirf user-saved check chahiye ho to
     * isUserConfigured() use karo.
     */
    fun isConfigured(): Boolean = load()?.isValid() == true

    fun isUserConfigured(): Boolean =
        safeBoolean("configured", false) && load()?.isValid() == true

    fun save(creds: FirebaseCredentials) {
        prefs.edit().apply {
            putString("project_id", creds.projectId)
            putString("app_id", creds.applicationId)
            putString("api_key", creds.apiKey)
            putString("sender_id", creds.gcmSenderId)
            putString("storage_bucket", creds.storageBucket)
            putString("database_url", creds.databaseUrl)
            putBoolean("configured", true)
        }.apply()
    }

    fun load(): FirebaseCredentials? {
        // Built-in default (project bihari-5581d) — buyer ke fresh install par bhi
        // license check chale, bina manual Firebase setup ke. Boss chahe to
        // Firebase Setup screen se apni credentials save karke override kar sakta hai.
        if (!safeBoolean("configured", false)) return DEFAULT_CREDS
        return FirebaseCredentials(
            projectId = safeString("project_id"),
            applicationId = safeString("app_id"),
            apiKey = safeString("api_key"),
            gcmSenderId = safeString("sender_id"),
            storageBucket = safeString("storage_bucket"),
            databaseUrl = safeString("database_url")
        )
    }

    fun clear() { prefs.edit().clear().apply() }

    companion object {
        @Volatile private var cachedPrefs: SharedPreferences? = null

        private fun sharedPrefs(context: Context): SharedPreferences =
            cachedPrefs ?: synchronized(this) {
                cachedPrefs ?: run {
                    val appCtx = context.applicationContext
                    try {
                        EncryptedSharedPreferences.create(
                            appCtx, "devbox_firebase",
                            MasterKey.Builder(appCtx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                        )
                    } catch (_: Exception) {
                        appCtx.getSharedPreferences("devbox_firebase_fallback", Context.MODE_PRIVATE)
                    }.also { cachedPrefs = it }
                }
            }

        private val DEFAULT_CREDS = FirebaseCredentials(
            projectId = "bihari-5581d",
            applicationId = "1:951917305124:android:ec10935df13d8f238aa7b1",
            apiKey = "AIzaSyDUthJiW6SRGQ9yfKsNtYXrQo8DGYgY4So",
            gcmSenderId = "951917305124",
            storageBucket = "bihari-5581d.firebasestorage.app",
            databaseUrl = "https://bihari-5581d-default-rtdb.firebaseio.com"
        )
    }
}
