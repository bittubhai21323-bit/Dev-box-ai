package com.example.devboxai.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

object FirebaseBootstrap {

    private const val TAG = "FirebaseBootstrap"
    private const val APP_NAME = "devbox_main"

    @Volatile private var initialized = false
    private val lock = Any()

    fun isRunning(): Boolean = initialized

    fun init(context: Context): Boolean = synchronized(lock) {
        val creds = FirebaseConfigStore(context).load()
        if (creds == null || !creds.isValid()) {
            Log.d(TAG, "No credentials saved — Firebase disabled")
            initialized = false; return false
        }
        // Bug fix (audit 2026-12-05): wahi project pehle se initialized ho to
        // apps delete karke dobara banana bekaar hai — listeners/FCM beech me
        // toot jaate the, aur concurrent init() calls (App start + license
        // verify + restart) ek dusre ke apps delete kar dete the.
        val existing = app()
        if (initialized && existing != null && existing.options.projectId == creds.projectId) {
            return true
        }
        return try {
            // FCM (push) sirf DEFAULT FirebaseApp ke saath kaam karta hai —
            // named app par token/message kabhi nahi aata tha. Isliye default app banao.
            FirebaseApp.getApps(context).forEach {
                try { it.delete() } catch (_: Exception) {}
            }
            val options = FirebaseOptions.Builder()
                .setProjectId(creds.projectId)
                .setApplicationId(creds.applicationId)
                .setApiKey(creds.apiKey)
                .setGcmSenderId(creds.gcmSenderId)
                // Bug fix: khaali bucket par Builder exception deta tha aur
                // poora init fail ho jata tha — bucket optional rakho.
                .apply { if (creds.storageBucket.isNotBlank()) setStorageBucket(creds.storageBucket) }
                .apply { if (creds.databaseUrl.isNotBlank()) setDatabaseUrl(creds.databaseUrl) }
                .build()
            FirebaseApp.initializeApp(context, options)
            installAppCheck()
            initialized = true
            Log.i(TAG, "Firebase initialized ✓ project=${creds.projectId}")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Firebase init failed", e)
            initialized = false; false
        }
    }

    /**
     * App Check (Boss 2026-12-05: "Koi bot bhi hit na kar paye").
     * Asli app Play Integrity se apni pehchan server ko deti hai; debug
     * builds me debug provider. Console me enforcement ON hone par bina
     * valid token wale (fake/bot) clients Firestore/Auth ko hit nahi
     * kar payenge. Abhi monitor mode — enforcement Boss test ke baad on karega.
     */
    private fun installAppCheck() {
        try {
            val appCheck = com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
            val provider = if (com.example.devboxai.BuildConfig.DEBUG) {
                com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory.getInstance()
            } else {
                com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            }
            appCheck.installAppCheckProviderFactory(provider)
            Log.i(TAG, "App Check installed ✓")
        } catch (e: Exception) {
            Log.e(TAG, "App Check install failed", e)
        }
    }

    fun app(): FirebaseApp? {
        return try {
            FirebaseApp.getInstance()
        } catch (_: Exception) {
            try {
                FirebaseApp.getInstance(APP_NAME)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun reset(context: Context) = synchronized(lock) {
        try {
            FirebaseApp.getApps(context).forEach {
                try { it.delete() } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        FirebaseConfigStore(context).clear()
        initialized = false
    }
}
