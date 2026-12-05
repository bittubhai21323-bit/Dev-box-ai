package com.example.devboxai.worker

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.example.devboxai.NotificationHelper
import com.example.devboxai.SettingsStore
import com.example.devboxai.backup.BackupManager
import kotlinx.coroutines.runBlocking

class AutoBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    private fun randomPassword(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        return (1..24).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }
    override fun doWork(): Result {
        return try {
            val store = SettingsStore(applicationContext)
            // Purana hardcoded password ("devbox-internal") public repo me hai — use
            // kabhi mat rakho. Blank ya wahi purana ho to random password bana ke save karo.
            var pwd = store.backupPassword
            if (pwd.isBlank() || pwd == "devbox-internal") {
                pwd = randomPassword()
                store.backupPassword = pwd
            }
            val r = runBlocking { BackupManager(applicationContext).createBackup(pwd) }
            if (r.ok) {
                // Backup ke saath data server par bhi save karo (best effort).
                // Sync fail ho to poora kaam retry hota tha — backup dobara
                // banta rehta tha. Sync ki galti yahin niglo.
                val syncMsg = try {
                    runBlocking { com.example.devboxai.firebase.CloudSync.syncNow(applicationContext) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "sync fail (backup local safe hai)"
                }
                NotificationHelper.show(applicationContext, "Auto-backup", r.message + " | " + syncMsg)
                Result.success()
            } else Result.retry()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // WorkManager ne kaam roka hai — retry karke turant dobara mat chalao
            throw e
        } catch (_: Exception) { Result.retry() }
    }
}
