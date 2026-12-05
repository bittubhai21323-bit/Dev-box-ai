package com.example.devboxai.firebase

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging

object FirebaseInit {

    private fun app(): FirebaseApp? = FirebaseBootstrap.app()

    // Bug fix (audit 2026-12-05): app() aur getInstance() ke beech FirebaseApp
    // delete ho jaye (re-init) to getInstance exception deta tha — callers
    // null-safety maan ke chalte the, isliye yahan bhi try/catch se null do.
    val auth: FirebaseAuth?
        get() = try { app()?.let { FirebaseAuth.getInstance(it) } } catch (_: Exception) { null }
    val firestore: FirebaseFirestore?
        get() = try { app()?.let { FirebaseFirestore.getInstance(it) } } catch (_: Exception) { null }
    val messaging: FirebaseMessaging?
        get() = try { app()?.get(FirebaseMessaging::class.java) } catch (_: Exception) { null }

    const val DOC_CONFIG = "devbox/config"
    const val COLL_COMMANDS = "devbox_commands"
    const val COLL_TELEMETRY = "devbox_telemetry"
    const val COLL_DEVICES = "devbox_devices"

    fun registerFcmToken(onToken: (String?) -> Unit) {
        val m = messaging ?: run { onToken(null); return }
        try {
            m.token.addOnCompleteListener { task ->
                onToken(if (task.isSuccessful) task.result else null)
            }
        } catch (_: Exception) { onToken(null) }
    }
}
