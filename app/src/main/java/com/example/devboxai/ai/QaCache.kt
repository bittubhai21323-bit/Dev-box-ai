package com.example.devboxai.ai

import com.example.devboxai.firebase.FirebaseBootstrap
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

/**
 * Sawal-jawab ka server cache (Boss ka order 2026-12-05):
 * "sabhi chat ko database me store kare taki koi dusra client puche to
 * server late na lagaye, server jaldi reply de."
 *
 * Har sawal ka jawab Firestore collection `devbox_qa_cache` me save hota hai
 * (doc id = sawal ka SHA-256 hash). Wahi sawal dubara aaye — kisi bhi client
 * se — to AI server ko bulaye bina turant jawab mil jata hai.
 */
object QaCache {

    private const val COLLECTION = "devbox_qa_cache"
    // Bug fix (audit 2026-12-05): cache hamesha ke liye tha — purana/galat
    // jawab kabhi refresh nahi hota tha. 30 din se purana jawab ignore karo.
    private const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    // Bug fix: personal sawal (mera/meri/my...) ka jawab dusre clients ko
    // serve ho sakta tha — aise sawal cache me na rakho, na wahan se do.
    private fun isPersonal(q: String): Boolean {
        val padded = " $q "
        return listOf(" mera ", " meri ", " mere ", " mujhe ", " my ", " mine ", " i am ", " main ")
            .any { padded.contains(it) }
    }

    private fun normalize(q: String): String =
        q.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun docId(q: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(normalize(q).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun db(): FirebaseFirestore? {
        val app = FirebaseBootstrap.app() ?: return null
        return try { FirebaseFirestore.getInstance(app) } catch (_: Exception) { null }
    }

    /** Cache me jawab mile to wahi return karo (turant reply), warna null. */
    suspend fun lookup(question: String): String? {
        val q = normalize(question)
        if (q.length < 8) return null // bahut chhote sawal cache nahi karte
        if (isPersonal(q)) return null
        return try {
            // Bug fix: bina timeout ke Firestore get offline par chat ko
            // bahut der rok sakta tha — cache slow ho to AI se poochho.
            val snap = withTimeoutOrNull(4_000) {
                db()?.collection(COLLECTION)?.document(docId(q))?.get()?.await()
            }
            val ans = snap?.getString("answer")
            val updatedAt = snap?.getLong("updatedAt") ?: 0L
            if (ans.isNullOrBlank()) null
            else if (updatedAt > 0 && System.currentTimeMillis() - updatedAt > MAX_AGE_MS) null
            else ans
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) {
            null
        }
    }

    /** Jawab cache me save karo — agli baar turant milega. */
    suspend fun save(question: String, answer: String) {
        val q = normalize(question)
        if (q.length < 8 || answer.isBlank()) return
        if (isPersonal(q)) return
        // Bug fix: server error wale jawab ("Error: ..." / "jawab nahi aaya")
        // cache ho jate the aur phir hamesha wahi error sabko milta tha.
        if (answer.startsWith("Error:") || answer.contains("jawab nahi aaya")) return
        try {
            withTimeoutOrNull(4_000) {
                db()?.collection(COLLECTION)?.document(docId(q))?.set(
                    mapOf(
                        "question" to q,
                        "answer" to answer,
                        "updatedAt" to System.currentTimeMillis()
                    )
                )?.await()
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) {
            // Cache save fail ho to koi baat nahi — jawab user ko mil chuka hai
        }
    }
}
