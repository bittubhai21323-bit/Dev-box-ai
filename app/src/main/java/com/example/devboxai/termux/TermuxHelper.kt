package com.example.devboxai.termux

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

object TermuxHelper {

    private const val TERMUX_PKG = "com.termux"
    private const val TERMUX_SERVICE = "com.termux.app.RunCommandService"
    private const val BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
    private const val HOME = "/data/data/com.termux/files/home"

    const val RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"

    /** Last failure reason, so the UI can show WHY a command failed. */
    @Volatile var lastError: String? = null
        private set

    // Har command ko alag request id: pehle time-based id do commands ke
    // liye takra sakta tha — PendingIntent overwrite hoke result galat
    // command ko mil jata tha.
    private val idCounter = AtomicInteger((System.currentTimeMillis() % 100_000).toInt())
    private fun nextRequestId(): Int = idCounter.incrementAndGet()

    /** Shell ke liye single-quote escape: password/path me ' ya $ ho to command tootega nahi. */
    fun shQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun hasRunPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, RUN_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun isTermuxInstalled(context: Context): Boolean =
        try { context.packageManager.getPackageInfo(TERMUX_PKG, 0); true }
        catch (_: Exception) { false }

    fun openTermux(context: Context): Boolean = try {
        val intent = context.packageManager.getLaunchIntentForPackage(TERMUX_PKG) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent); true
    } catch (_: Exception) { false }

    // Background se plain startService Android 12+ par IllegalStateException
    // deta hai — pehle wahi try karo (foreground flow pehle jaisa), fail ho
    // to foreground service ke roop me start karo.
    private fun startTermux(context: Context, intent: Intent) {
        try {
            context.startService(intent)
        } catch (e: IllegalStateException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                throw e
            }
        }
    }

    fun run(context: Context, command: String): Boolean = try {
        val intent = baseIntent().apply {
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", command))
        }
        startTermux(context, intent); lastError = null; true
    } catch (e: Exception) { Log.e("TermuxHelper", "run", e); lastError = "${e.javaClass.simpleName}: ${e.message}"; false }

    fun runWithResult(
        context: Context,
        command: String,
        requestId: Int = nextRequestId()
    ): Boolean = try {
        val pending = PendingIntent.getBroadcast(
            context, requestId,
            Intent(TermuxResultReceiver.ACTION)
                .setPackage(context.packageName)
                .putExtra(TermuxResultReceiver.EXTRA_REQUEST_ID, requestId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val intent = baseIntent().apply {
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-c", command))
            putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending)
        }
        startTermux(context, intent); lastError = null; true
    } catch (e: Exception) { Log.e("TermuxHelper", "runWithResult", e); lastError = "${e.javaClass.simpleName}: ${e.message}"; false }

    suspend fun runAndWait(
        context: Context,
        command: String,
        timeoutMs: Long = 180_000
    ): TermuxResultBus.Result? {
        val id = nextRequestId()
        // Pehle collector dusre thread par ek plain var me result likhta tha
        // aur ye loop use padhta tha — bina volatile ke result kabhi dikhta
        // hi nahi tha aur har command timeout tak atka rehta tha. Uske baad
        // Flow collector bhi command ke baad subscribe hota tha — tez result
        // kho jata tha. Ab waiter command bhejne se PEHLE register hota hai,
        // aur cancel/timeout par finally me saaf ho jata hai (leak nahi).
        val deferred = TermuxResultBus.register(id)
        try {
            if (!runWithResult(context, command, id)) return null
            return withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            TermuxResultBus.unregister(id)
        }
    }

    fun installPackages(context: Context, packages: List<String>): Boolean {
        // Package naam seedha shell command me jate the — ajeeb characters
        // wala naam command tod/injection kar sakta tha. Sirf sahi naam lo.
        val safe = packages.filter { it.matches(Regex("""^[A-Za-z0-9][A-Za-z0-9._+\-]*$""")) }
        if (safe.isEmpty()) return false
        val list = safe.joinToString(" ")
        return run(context, "export DEBIAN_FRONTEND=noninteractive; yes | pkg update -y; pkg install -y $list")
    }

    private fun baseIntent(): Intent = Intent().apply {
        setClassName(TERMUX_PKG, TERMUX_SERVICE)
        action = "com.termux.RUN_COMMAND"
        putExtra("com.termux.RUN_COMMAND_PATH", BASH_PATH)
        putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME)
        putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
    }
}
