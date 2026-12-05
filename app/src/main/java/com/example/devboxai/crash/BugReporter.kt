package com.example.devboxai.crash

import android.content.Context
import android.util.Log
import com.example.devboxai.DevBoxApp
import com.example.devboxai.firebase.FirebaseBootstrap
import com.example.devboxai.firebase.FirebaseInit
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import java.io.File

class BugReporter(private val context: Context) {

    private val app = context.applicationContext as? DevBoxApp

    suspend fun uploadPending(): Int {
        if (!FirebaseBootstrap.isRunning()) return 0
        val db = FirebaseInit.firestore ?: return 0
        // Directory skip karo, ek run me zyada se zyada 20 bhejo
        val files = File(context.filesDir, "crashes").listFiles()
            ?.filter { it.isFile }?.take(20) ?: return 0
        var uploaded = 0

        for (f in files) {
            try {
                // Poori file memory me mat laao — badi/kharab file par OOM hota tha
                val content = f.inputStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0
                    while (total < buf.size) {
                        val n = input.read(buf, total, buf.size - total)
                        if (n == -1) break
                        total += n
                    }
                    String(buf, 0, total, Charsets.UTF_8)
                }
                val lines = content.lines()
                val meta = lines.takeWhile { it.contains("=") }
                    .associate { it.substringBefore("=") to it.substringAfter("=") }
                val stack = content.substringAfter("\n\n", "")

                db.collection("devbox_crashes").add(
                    mapOf(
                        "deviceId" to (app?.deviceId ?: "unknown"),
                        "version" to (meta["version"] ?: "?"),
                        "android" to (meta["android"] ?: "?"),
                        "device" to (meta["device"] ?: "?"),
                        "timestamp" to FieldValue.serverTimestamp(),
                        "stack" to stack.take(8000),
                        "filename" to f.name
                    )
                ).await()
                f.delete()
                uploaded++
            } catch (e: Exception) {
                Log.w("BugReporter", "upload failed: ${f.name}", e)
            }
        }
        return uploaded
    }

    fun localCrashes(): List<File> =
        File(context.filesDir, "crashes").listFiles()?.filter { it.isFile } ?: emptyList()

    fun clearLocal() {
        File(context.filesDir, "crashes").listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }
}
