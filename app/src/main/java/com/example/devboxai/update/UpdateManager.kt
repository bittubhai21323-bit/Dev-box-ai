package com.example.devboxai.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class UpdateManager(ctx: Context) {

    // Bug fix (audit 2026-12-05): Activity context store hone se leak hota
    // tha (screens remember{} me UpdateManager rakhte hain) — hamesha
    // applicationContext rakho.
    private val context: Context = ctx.applicationContext

    data class UpdateInfo(
        val available: Boolean,
        val versionName: String = "",
        val versionCode: Int = 0,
        val apkUrl: String = "",
        val changelog: String = "",
        val mandatory: Boolean = false
    )

    companion object {
        private const val RELEASE_API =
            "https://api.github.com/repos/bittubhai21323-bit/Dev-box-ai/releases/tags/devbox-v11-debug"
        private const val PREF_STAMP = "installed_asset_stamp"

        // Bug fix: pehle har check/download par naya OkHttpClient banta tha
        // (pools/threads leak). Ab ek shared client, explicit timeouts ke saath.
        private val sharedClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Checks the GitHub release for a newer APK. The release asset is replaced
     * on every build, so its "updated_at" stamp identifies the build.
     * On the very first check the current stamp is stored (the installed APK
     * is treated as current). Call markInstalled() right before installing
     * a downloaded update so the new version does not re-report it.
     */
    suspend fun checkFromGitHub(): UpdateInfo = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("devbox_update", Context.MODE_PRIVATE)
        // Cache: GitHub allows only 60 unauthenticated checks/hour per IP,
        // so reuse the last result for 30 minutes instead of failing silently.
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong("last_check_time", 0L)
        if (now - lastCheck < 30 * 60 * 1000) {
            val cachedStamp = prefs.getString("cached_stamp", "") ?: ""
            val cachedUrl = prefs.getString("cached_url", "") ?: ""
            if (cachedStamp.isNotBlank() && cachedUrl.isNotBlank()) {
                return@withContext UpdateInfo(
                    available = isNewer(cachedStamp, prefs.getString(PREF_STAMP, null)),
                    versionName = "naya build",
                    apkUrl = cachedUrl,
                    changelog = "Stamp: $cachedStamp"
                )
            }
        }
        try {
            val req = Request.Builder().url(RELEASE_API)
                .header("Accept", "application/vnd.github+json").build()
            sharedClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext UpdateInfo(false)
                val body = res.body?.string() ?: return@withContext UpdateInfo(false)
                val json = org.json.JSONObject(body)
                val assets = json.optJSONArray("assets") ?: return@withContext UpdateInfo(false)
                var stamp = ""
                var url = ""
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    if (a.optString("name") == "app-debug.apk") {
                        stamp = a.optString("updated_at")
                        url = a.optString("browser_download_url")
                        break
                    }
                }
                if (stamp.isBlank() || url.isBlank()) return@withContext UpdateInfo(false)
                prefs.edit()
                    .putLong("last_check_time", now)
                    .putString("cached_stamp", stamp)
                    .putString("cached_url", url)
                    .apply()
                UpdateInfo(
                    available = isNewer(stamp, prefs.getString(PREF_STAMP, null)),
                    versionName = "naya build",
                    apkUrl = url,
                    changelog = "Stamp: $stamp"
                )
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) {
            Log.w("UpdateManager", "GitHub check failed", e)
            UpdateInfo(false)
        }
    }

    /**
     * A build counts as new only if the release asset is newer than the
     * installed APK's last-update time AND we have not already installed
     * this exact asset. This avoids both the false "update hai" loop after
     * installing and the missed update when the installer is cancelled.
     */
    private fun isNewer(stamp: String, stored: String?): Boolean {
        if (stored == stamp) return false
        val assetTime = try {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                .parse(stamp)?.time ?: 0L
        } catch (_: Exception) { 0L }
        val installedAt = try {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        } catch (_: Exception) { 0L }
        return assetTime > installedAt + 120_000
    }

    fun markInstalled(stamp: String) {
        context.getSharedPreferences("devbox_update", Context.MODE_PRIVATE)
            .edit().putString(PREF_STAMP, stamp).apply()
    }

    fun checkFromRemoteConfig(
        latestCode: Int, latestName: String, apkUrl: String, changelog: String, mandatory: Boolean
    ): UpdateInfo {
        val currentCode = currentVersionCode()
        val available = latestCode > currentCode && apkUrl.isNotBlank()
        return UpdateInfo(available, latestName, latestCode, apkUrl, changelog, mandatory)
    }

    suspend fun downloadApk(url: String, onProgress: (Int) -> Unit = {}): File? =
        withContext(Dispatchers.IO) {
            // Update sirf HTTPS se aayega — http wala URL kabhi download nahi hoga
            if (!url.startsWith("https://")) return@withContext null
            // Bug fix (audit 2026-12-05): pehle purani achhi APK pehle delete
            // hoti thi, phir download fail ho to kuch nahi bachta tha; aur
            // cancel/fail par aadhi file wahi padhi rehti thi. Ab .tmp me
            // download karo, pura hone par hi final naam do.
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val out = dir.resolve("devbox_update.apk")
            val tmp = dir.resolve("devbox_update.apk.tmp")
            try {
                if (tmp.exists()) tmp.delete()

                val req = Request.Builder().url(url).build()
                sharedClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val body = res.body ?: return@withContext null
                    val total = body.contentLength()
                    var read = 0L
                    body.byteStream().use { ins ->
                        tmp.outputStream().use { os ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val n = ins.read(buf)
                                if (n <= 0) break
                                os.write(buf, 0, n)
                                read += n
                                if (total > 0) onProgress(((read * 100) / total).toInt())
                            }
                        }
                    }
                    // Adhoora download installer ko "corrupt package" deta hai — pehle hi rok do
                    if ((total > 0 && read < total) || tmp.length() == 0L) {
                        tmp.delete(); return@withContext null
                    }
                }
                if (out.exists()) out.delete()
                if (!tmp.renameTo(out)) { tmp.delete(); return@withContext null }
                out
            } catch (e: CancellationException) { tmp.delete(); throw e }
              catch (e: Exception) { tmp.delete(); null }
        }

    fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            context.packageManager.canRequestPackageInstalls()
        else true

    fun requestInstallPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !canInstallPackages()) {
            // Bug fix: kuch OEMs par ye activity nahi milti — bina try/catch
            // ActivityNotFoundException se crash hota tha.
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {}
        }
    }

    /**
     * Downloaded APK tabhi install karo jab uska package name aur signing
     * certificate installed app se match kare — galat/nakli APK yahin ruk jayega.
     */
    private fun isTrustedUpdate(apkFile: File): Boolean = try {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28)
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") android.content.pm.PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (archive == null || archive.packageName != context.packageName) false
        else {
            fun certs(pi: android.content.pm.PackageInfo): Set<String> =
                if (Build.VERSION.SDK_INT >= 28)
                    pi.signingInfo?.apkContentsSigners?.map {
                        java.security.MessageDigest.getInstance("SHA-256")
                            .digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
                    }?.toSet() ?: emptySet()
                else @Suppress("DEPRECATION") pi.signatures?.map {
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
                }?.toSet() ?: emptySet()
            val a = certs(archive); val b = certs(installed)
            a.isNotEmpty() && a == b
        }
    } catch (_: Exception) { false }

    fun installApk(apkFile: File): Boolean {
        if (!isTrustedUpdate(apkFile)) return false
        // Classic installer intent: opens the system install dialog directly.
        // (PackageInstaller sessions need a user-confirmation intent to be
        // launched from the result receiver, which silently stalled before.)
        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) { false }
    }

    fun installApkFallback(apkFile: File): Boolean {
        if (canInstallPackages()) return installApk(apkFile)
        requestInstallPermission()
        return false
    }

    fun currentVersionCode(): Int = try {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pi.versionCode
    } catch (_: Exception) { 0 }

    fun currentVersionName(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }
}
