package com.example.devboxai.backup

import android.content.Context
import android.util.Log
import com.example.devboxai.DevBoxApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupManager(private val context: Context) {

    private val app = context.applicationContext as DevBoxApp

    data class Result(val ok: Boolean, val file: File? = null, val message: String = "")

    suspend fun createBackup(password: String): Result = withContext(Dispatchers.IO) {
        if (password.length < 6) {
            return@withContext Result(false, null, "Backup password kam se kam 6 characters ka rakho")
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
        val tmpZip = File(backupDir, "tmp_$stamp.zip")
        val finalEnc = File(backupDir, "devbox_$stamp.dbk")
        try {
            try {
                // Cursor ko consume karna zaroori hai, warna PRAGMA chalta hi nahi
                app.db.openHelper.writableDatabase
                    .query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            } catch (e: Exception) { Log.w("Backup", "checkpoint failed", e) }

            ZipOutputStream(tmpZip.outputStream().buffered()).use { zip ->
                addFile(zip, context.getDatabasePath("devbox.db"), "db/devbox.db")
                context.filesDir.parentFile?.let { dataDir ->
                    File(dataDir, "shared_prefs").listFiles()?.forEach { f ->
                        if (f.name.startsWith("devbox")) addFile(zip, f, "prefs/${f.name}")
                    }
                }
                val manifest = buildString {
                    appendLine("version=${appVersion()}")
                    appendLine("created=${System.currentTimeMillis()}")
                    appendLine("deviceId=${app.deviceId}")
                    appendLine("android=${android.os.Build.VERSION.SDK_INT}")
                }
                zip.putNextEntry(ZipEntry("manifest.txt"))
                zip.write(manifest.toByteArray()); zip.closeEntry()
            }

            BackupCrypto.encrypt(tmpZip, finalEnc, password)
            pruneOldBackups(backupDir)

            Result(true, finalEnc, "Backup created: ${finalEnc.name} (${finalEnc.length() / 1024}KB)")
        } catch (e: Exception) {
            Log.e("Backup", "backup failed", e)
            // Aadha encrypted file valid backup jaisa na dikhe
            try { finalEnc.delete() } catch (_: Exception) { }
            Result(false, null, "Backup error: ${e.message}")
        } finally {
            // Plaintext zip (DB + prefs) kabhi peeche na rahe — success ho ya fail
            try { tmpZip.delete() } catch (_: Exception) { }
        }
    }

    suspend fun restoreBackup(encFile: File, password: String): Result =
        withContext(Dispatchers.IO) {
            val tmpZip = File(context.cacheDir, "restore_${System.currentTimeMillis()}.zip")
            try {
                BackupCrypto.decrypt(encFile, tmpZip, password)
                var restored = 0
                java.util.zip.ZipInputStream(tmpZip.inputStream().buffered()).use { zip ->
                    var e = zip.nextEntry
                    while (e != null) {
                        val name = e.name
                        // Directory entry par file kabhi mat likho — "db/"
                        // entry DB ko 0-byte kar deti thi
                        if (e.isDirectory) { zip.closeEntry(); e = zip.nextEntry; continue }
                        if (name.startsWith("db/")) {
                            val target = context.getDatabasePath("devbox.db")
                            target.parentFile?.mkdirs()
                            // Pehle temp file me likho, phir rename — beech me
                            // fail ho to purani DB safe rahegi
                            val tmpDb = File(target.parentFile, "devbox.db.restore-tmp")
                            try {
                                tmpDb.outputStream().use { zip.copyTo(it) }
                                try { app.db.close() } catch (_: Exception) {}
                                if (!tmpDb.renameTo(target)) {
                                    // Rename fail (cross-device) — copy fallback
                                    tmpDb.inputStream().use { input ->
                                        target.outputStream().use { input.copyTo(it) }
                                    }
                                    tmpDb.delete()
                                }
                                File(target.path + "-wal").delete()
                                File(target.path + "-shm").delete()
                                File(target.path + "-journal").delete()
                                restored++
                            } catch (ex: Exception) {
                                try { tmpDb.delete() } catch (_: Exception) { }
                                throw ex
                            }
                        } else if (name.startsWith("prefs/")) {
                            val fileName = name.removePrefix("prefs/")
                            // Zip Slip guard: sirf simple .xml naam, koi "/" ya ".." nahi
                            if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..") || !fileName.endsWith(".xml")) {
                                zip.closeEntry(); e = zip.nextEntry; continue
                            }
                            val target = File(context.filesDir.parentFile, "shared_prefs/$fileName")
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it) }
                            restored++
                        }
                        zip.closeEntry(); e = zip.nextEntry
                    }
                }
                if (restored == 0) {
                    Result(false, null, "Restore error: backup me koi file nahi mili (galat file ya password?)")
                } else {
                    Result(true, null, "Restored $restored files. Restart app to load.")
                }
            } catch (e: Exception) {
                Result(false, null, "Restore error: ${e.message}")
            } finally {
                // Decrypted plaintext zip cache me kabhi peeche na rahe
                try { tmpZip.delete() } catch (_: Exception) { }
            }
        }

    fun listBackups(): List<File> {
        val dir = File(context.filesDir, "backups")
        return dir.listFiles { f -> f.extension == "dbk" }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    private fun addFile(zip: ZipOutputStream, file: File, entryName: String) {
        if (!file.exists()) return
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
    }

    private fun pruneOldBackups(dir: File) {
        dir.listFiles { f -> f.extension == "dbk" }
            ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
    }

    private fun appVersion(): String = try {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            ).versionName ?: "?"
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        }
    } catch (_: Exception) { "?" }
}
