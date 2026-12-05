package com.example.devboxai.ai

import com.example.devboxai.firebase.FirebaseBootstrap
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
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
        return try {
            val snap = db()?.collection(COLLECTION)?.document(docId(q))?.get()?.await()
            val ans = snap?.getString("answer")
            if (ans.isNullOrBlank()) null else ans
        } catch (_: Exception) {
            null
        }
    }

    /** Jawab cache me save karo — agli baar turant milega. */
    suspend fun save(question: String, answer: String) {
        val q = normalize(question)
        if (q.length < 8 || answer.isBlank()) return
        try {
            db()?.collection(COLLECTION)?.document(docId(q))?.set(
                mapOf(
                    "question" to q,
                    "answer" to answer,
                    "updatedAt" to System.currentTimeMillis()
                )
            )?.await()
        } catch (_: Exception) {
            // Cache save fail ho to koi baat nahi — jawab user ko mil chuka hai
        }
    }
}
