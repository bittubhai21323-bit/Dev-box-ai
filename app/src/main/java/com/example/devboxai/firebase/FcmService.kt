package com.example.devboxai.firebase

import android.util.Log
import com.example.devboxai.DevBoxApp
import com.example.devboxai.NotificationHelper
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FcmService : FirebaseMessagingService() {

    // Bug fix (audit 2026-12-05): pehle har message par naya
    // CoroutineScope(IO).launch banta tha bina SupervisorJob ke — DB insert
    // fail hone par uncaught exception service/process ko crash kar sakta tha.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNewToken(token: String) {
        Log.d("FCM", "New token received")
        if (!FirebaseBootstrap.isRunning()) return
        val app = applicationContext as DevBoxApp
        FirebaseInit.firestore?.collection(FirebaseInit.COLL_DEVICES)
            ?.document(app.deviceId)
            ?.set(mapOf(
                "token" to token,
                "model" to android.os.Build.MODEL,
                "manufacturer" to android.os.Build.MANUFACTURER,
                "android" to android.os.Build.VERSION.SDK_INT,
                "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            ))
            ?.addOnFailureListener { e -> Log.w("FCM", "Device save fail (sign-in chahiye?): ${e.message}") }
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        if (!FirebaseBootstrap.isRunning()) return
        val data = msg.data
        val action = data["action"] ?: return
        val pkg = data["packageName"] ?: ""
        val text = data["text"] ?: ""
        val app = applicationContext as DevBoxApp

        scope.launch {
          try {
            val result = when (action) {
                "notify" -> {
                    NotificationHelper.show(this@FcmService, "📩 Admin", text.ifBlank { "message" })
                    "notified"
                }
                "block_app" -> {
                    // Bug fix: khaali packageName par "" PK wali row ban jati thi.
                    if (pkg.isBlank()) "no package"
                    else {
                        app.db.blockedAppDao().insert(
                            com.example.devboxai.data.BlockedApp(packageName = pkg, appLabel = pkg, reason = text)
                        )
                        "blocked $pkg"
                    }
                }
                "kill_app" -> {
                    if (pkg.isBlank()) "no package"
                    else {
                        val ok = com.example.devboxai.security.RootProcessManager.killApp(
                            this@FcmService, pkg
                        )
                        if (ok) "kill sent" else "root needed"
                    }
                }
                else -> "queued via firestore"
            }
            NotificationHelper.show(this@FcmService, "FCM: $action", result)
          } catch (e: Exception) {
            Log.w("FCM", "Message handle fail: ${e.message}")
          }
        }
    }
}
