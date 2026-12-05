package com.example.devboxai.license

import android.content.Context
import android.provider.Settings
import com.example.devboxai.SettingsStore
import com.example.devboxai.firebase.AdminAuth
import com.example.devboxai.firebase.FirebaseInit
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/**
 * DevBox license system (Boss, 2026-12-05).
 *
 * Kaise kaam karta hai:
 * - Boss (Firebase Admin login) hamesha licensed — uska apna phone kabhi lock nahi hoga.
 *   Firebase me public sign-up band hai, isliye sign-in sirf Boss hi kar sakta hai.
 * - Buyer ko key milti hai (DEVBOX-XXXX-XXXX-XXXX). App key ka SHA-256 hash bana ke
 *   Firestore collection "devbox_licenses" me wahi doc-id dhundti hai.
 * - Doc fields: active (bool), expiry (number, epoch millis), deviceId (string),
 *   buyer (string). Pehli baar deviceId khaali ho to app apna deviceId likh deti hai
 *   (key ek hi phone par bandh jati hai).
 * - Offline grace: ek baar verify ho jaye to bina internet 7 din tak app chalegi,
 *   basharte expiry na nikli ho.
 */
object LicenseManager {

    const val COLL_LICENSES = "devbox_licenses"
    private const val OFFLINE_GRACE_MS = 7L * 24 * 60 * 60 * 1000

    sealed class Result {
        object Licensed : Result()
        data class Denied(val reason: String) : Result()
    }

    fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.trim().uppercase().toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun deviceId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

    /** Bina network ke quick check — Boss login ya offline grace.
     *  Boss (2026-12-05): key ek baar is device par verify ho jaye to device
     *  hamesha allow rahe — sirf expiry (jitne din ka license) tak. */
    fun quickLicensed(context: Context): Boolean {
        if (AdminAuth.isSignedIn) return true
        val store = SettingsStore(context)
        if (store.licenseKey.isBlank()) return false
        val now = System.currentTimeMillis()
        if (store.licenseExpiry in 1..now) return false
        return store.licenseLastCheck > 0
    }

    /** Saved key ko server (Firestore) se verify karo. */
    suspend fun verifySaved(context: Context): Result {
        if (AdminAuth.isSignedIn) return Result.Licensed
        val store = SettingsStore(context)
        val key = store.licenseKey
        if (key.isBlank()) return Result.Denied("License key nahi hai")
        return verify(context, key)
    }

    /** Nayi key dal ke verify karo; sahi ho to save kar do. */
    suspend fun activate(context: Context, rawKey: String): Result {
        if (AdminAuth.isSignedIn) return Result.Licensed
        val key = rawKey.trim().uppercase()
        if (!key.startsWith("DEVBOX-") || key.length < 15) {
            return Result.Denied("Key ka format galat hai (DEVBOX-XXXX-XXXX-XXXX)")
        }
        val result = verify(context, key)
        if (result is Result.Licensed) {
            SettingsStore(context).licenseKey = key
        }
        return result
    }

    private suspend fun verify(context: Context, key: String): Result {
        val db = FirebaseInit.firestore
            ?: return Result.Denied("Server se connect nahi ho paya — internet/Firebase check karo")
        return try {
            val docId = sha256(key)
            val snap = db.collection(COLL_LICENSES).document(docId).get().await()
            if (!snap.exists()) return Result.Denied("Ye key server par nahi mili")
            val active = snap.getBoolean("active") ?: false
            if (!active) return Result.Denied("Ye key band (inactive) hai")
            val expiry = snap.getLong("expiry") ?: 0L
            val now = System.currentTimeMillis()
            if (expiry in 1..now) return Result.Denied("Key ki expiry nikal gayi hai")
            val boundDevice = snap.getString("deviceId") ?: ""
            val myDevice = deviceId(context)
            if (boundDevice.isBlank()) {
                // Pehli baar — key ko is phone se bandh do
                db.collection(COLL_LICENSES).document(docId)
                    .update("deviceId", myDevice).await()
            } else if (boundDevice != myDevice) {
                return Result.Denied("Ye key dusre phone par pehle se lagi hai")
            }
            val store = SettingsStore(context)
            store.licenseLastCheck = now
            store.licenseExpiry = expiry
            Result.Licensed
        } catch (e: Exception) {
            // Network fail — offline grace dekho
            if (quickLicensed(context)) Result.Licensed
            else Result.Denied("Server se jawab nahi aaya — internet check karke phir try karo")
        }
    }
}
