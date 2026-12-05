package com.example.devboxai.license

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.devboxai.SettingsStore
import com.example.devboxai.firebase.AdminAuth
import com.example.devboxai.firebase.FirebaseInit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.UUID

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

    // Security (2026-12-05): sirf Boss ka apna Firebase UID hi admin bypass dega.
    // Sirf "koi bhi signed-in user" check karne se koi bhi apna account bana ke
    // bypass kar sakta tha (sign-up REST API se bhi hota hai). Boss ke paas
    // apni license key bhi hai, isliye UID badle to bhi key se app khulega.
    private const val BOSS_UID = "O7uVTQCpbMQbZfY12mgQkjTBnj73"

    fun isAdmin(): Boolean = AdminAuth.currentUid == BOSS_UID

    /**
     * Security (2026-12-05): phone ki ghadi peeche karke expiry bypass rokna.
     * Effective time = max(wall clock, sabse bada dekha gaya wall time,
     * verify ke time ka wall + tab se elapsedRealtime ka antar).
     * Ghadi peeche karne se elapsedRealtime nahi ghata, isliye expiry nahi bachegi.
     */
    private fun effectiveNow(store: SettingsStore): Long {
        val wall = System.currentTimeMillis()
        var best = maxOf(wall, store.licenseMaxWallSeen)
        val elapsedAnchor = store.licenseElapsedAnchor
        val wallAnchor = store.licenseWallAnchor
        if (elapsedAnchor > 0 && wallAnchor > 0) {
            val elapsed = SystemClock.elapsedRealtime()
            if (elapsed >= elapsedAnchor) {
                best = maxOf(best, wallAnchor + (elapsed - elapsedAnchor))
            }
        }
        if (best > store.licenseMaxWallSeen) store.licenseMaxWallSeen = best
        return best
    }

    sealed class Result {
        object Licensed : Result()
        data class Denied(val reason: String) : Result()
    }

    /**
     * App ki apni signing certificate ka SHA-256 (Boss 2026-12-05:
     * "Dusre ya modified APK ko server khud block kar de").
     * Server par `devbox_app_config/app` doc me `certSha256` field me asli
     * app ka hash rakha jata hai. Modified/re-signed APK ka hash alag hoga
     * → server verify par hi block. Doc/field na ho to allow (Boss lock na ho).
     */
    fun ownCertSha256(context: Context): String? {
        return try {
            val pm = context.packageManager
            val info = if (android.os.Build.VERSION.SDK_INT >= 28) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
            }
            val sigs = if (android.os.Build.VERSION.SDK_INT >= 28) {
                info.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION") info.signatures
            }
            val first = sigs?.firstOrNull() ?: return null
            val bytes = MessageDigest.getInstance("SHA-256").digest(first.toByteArray())
            bytes.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun sha256(text: String): String {
        // Bug fix: charset explicit rakho — default charset device/locale par
        // nirbhar ho sakta hai, hash mismatch se sahi key bhi fail hoti.
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(text.trim().uppercase().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun deviceId(context: Context): String {
        // Bug fix (audit 2026-12-05): ANDROID_ID null/khaali aane par pehle
        // "unknown" bandh jata tha — phir har "unknown" wala phone usi key
        // ko apna maan leta tha (key sharing bypass). Kuch devices par
        // mashhoor kharab value 9774d56d682e549c bhi aati hai. Aise me
        // encrypted prefs me persistent random UUID rakho.
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) { null }
        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") return androidId
        val store = SettingsStore(context)
        var uuid = store.licenseDeviceUuid
        if (uuid.isBlank()) {
            uuid = "uuid-" + UUID.randomUUID().toString()
            store.licenseDeviceUuid = uuid
        }
        return uuid
    }

    /** Bina network ke quick check — Boss login ya offline grace.
     *  Boss (2026-12-05): key ek baar is device par verify ho jaye to device
     *  hamesha allow rahe — sirf expiry (jitne din ka license) tak. */
    fun quickLicensed(context: Context): Boolean {
        if (isAdmin()) return true
        val store = SettingsStore(context)
        // Plain-prefs fallback me license fields edit ho sakte hain — offline
        // bharosa nahi, server verify zaroori.
        if (!store.isEncrypted) return false
        if (store.licenseKey.isBlank()) return false
        if (store.licenseLastCheck <= 0) return false
        val now = effectiveNow(store)
        if (store.licenseExpiry in 1..now) return false
        // Bug fix (audit 2026-12-05): OFFLINE_GRACE_MS pehle dead code tha.
        // Expiry wali key Boss rule ke hisaab se expiry tak chalegi, lekin
        // expiry=0 (server doc me field missing) wali key hamesha ke liye
        // offline allow ho jati thi — band ki hui key bhi kabhi lock nahi
        // hoti thi. Ab expiry=0 par 7 din ka offline grace lagega.
        if (store.licenseExpiry <= 0 && now - store.licenseLastCheck > OFFLINE_GRACE_MS) return false
        // Bug fix: server se mila asli cert hash offline bhi check karo —
        // pehle modified APK offline quick-check se aaram se nikal jata tha.
        val allowedCert = store.licenseCertSha256
        if (allowedCert.isNotBlank()) {
            val mine = ownCertSha256(context)?.lowercase()
            if (mine != null && mine != allowedCert) return false
        }
        return true
    }

    /** Saved key ko server (Firestore) se verify karo. */
    suspend fun verifySaved(context: Context): Result {
        if (isAdmin()) return Result.Licensed
        val store = SettingsStore(context)
        val key = store.licenseKey
        if (key.isBlank()) return Result.Denied("License key nahi hai")
        return verify(context, key)
    }

    /** Nayi key dal ke verify karo; sahi ho to save kar do. */
    suspend fun activate(context: Context, rawKey: String): Result {
        if (isAdmin()) return Result.Licensed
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
        // Bug fix (audit 2026-12-05): Firestore get().await() par koi timeout
        // nahi tha — offline/slow network par License screen hamesha ke liye
        // "Check ho raha hai..." par atki rehti thi. Ab 20s timeout hai.
        return withTimeoutOrNull(20_000) { verifyOnline(context, key) }
            ?: Result.Denied("Server se jawab nahi aaya — internet check karke phir try karo")
    }

    private suspend fun verifyOnline(context: Context, key: String): Result {
        // Firebase kabhi-kabhi app start par init nahi hota (creds baad me
        // save hue hon) — pehle ek baar init try karo, warna sahi key bhi
        // "server se connect nahi ho paya" par atki rehti thi.
        if (FirebaseInit.firestore == null) {
            try { com.example.devboxai.firebase.FirebaseBootstrap.init(context) } catch (_: Exception) {}
        }
        val db = FirebaseInit.firestore
            ?: return Result.Denied("Server se connect nahi ho paya — internet/Firebase check karo")
        // Modified APK block (Boss 2026-12-05): server par rakhe asli
        // signature hash se match na ho to app yahi ruk jayegi.
        try {
            val cfg = db.collection("devbox_app_config").document("app").get().await()
            val allowed = cfg.getString("certSha256")?.trim()?.lowercase()
            if (!allowed.isNullOrBlank()) {
                // Offline quick-check ke liye hash yaad rakho.
                SettingsStore(context).licenseCertSha256 = allowed
                val mine = ownCertSha256(context)?.lowercase()
                if (mine != null && mine != allowed) {
                    return Result.Denied("Ye app modified hai — asli DevBox AI website se lo")
                }
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) {
            // Config na mile to block nahi — Boss ka app kabhi lock na ho
        }
        return try {
            val docId = sha256(key)
            val snap = db.collection(COLL_LICENSES).document(docId).get().await()
            if (!snap.exists()) return Result.Denied("Ye key server par nahi mili")
            val active = snap.getBoolean("active") ?: false
            if (!active) return Result.Denied("Ye key band (inactive) hai")
            val expiry = snap.getLong("expiry") ?: 0L
            val store = SettingsStore(context)
            var now = effectiveNow(store)
            if (expiry in 1..now) {
                // Bug fix: ghadi ek baar aage set ho jaye to maxWallSeen
                // poison ho jata tha aur sahi key hamesha "expired" dikhti
                // thi. Server doc wall-clock par abhi valid hai to anchors
                // wall time par reset karke heal kar do.
                val wallNow = System.currentTimeMillis()
                if (expiry > wallNow) {
                    store.licenseMaxWallSeen = wallNow
                    now = wallNow
                } else {
                    return Result.Denied("Key ki expiry nikal gayi hai")
                }
            }
            // Privacy (Boss 2026-12-05): server par device ki asli ID nahi,
            // sirf uska HASH jayega — hash se asli ID/IP wapas nahi ban sakta,
            // lekin wahi hash aane par pata chalega ye wahi phone hai.
            val myDevice = com.example.devboxai.firebase.PrivacyHash.deviceHash(deviceId(context))
            // Bug fix: pehle read-then-update alag-alag the — do phone ek
            // saath pehli baar activate karein to dono "blank" dekh kar
            // apna deviceId likh dete the. Ab transaction me bandho.
            val docRef = db.collection(COLL_LICENSES).document(docId)
            val boundOk = db.runTransaction { txn ->
                val s = txn.get(docRef)
                val bound = s.getString("deviceId") ?: ""
                when {
                    bound.isBlank() -> { txn.update(docRef, "deviceId", myDevice); true }
                    bound == myDevice -> true
                    else -> false
                }
            }.await()
            if (!boundOk) {
                return Result.Denied("Ye key dusre phone par pehle se lagi hai")
            }
            store.licenseLastCheck = now
            store.licenseExpiry = expiry
            // Monotonic anchor: ghadi peeche karne par bhi expiry sahi rahegi.
            store.licenseWallAnchor = now
            store.licenseElapsedAnchor = SystemClock.elapsedRealtime()
            Result.Licensed
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) {
            // Network fail — offline grace dekho.
            // Bug fix (audit 2026-12-05): grace sirf SAVED key ke liye hai.
            // Pehle nayi (unverified) key bhi purani key ke grace par
            // Licensed ho jati thi aur activate() use save kar deta tha —
            // koi bhi nakli key offline chal jati thi.
            val savedKey = SettingsStore(context).licenseKey
            if (savedKey.isNotBlank() && savedKey.equals(key, ignoreCase = true) && quickLicensed(context)) {
                Result.Licensed
            } else {
                Result.Denied("Server se jawab nahi aaya — internet check karke phir try karo")
            }
        }
    }
}
