package com.example.devboxai.security

import android.content.Context
import com.example.devboxai.termux.TermuxHelper

object RootProcessManager {

    /** Sirf asli Android package naam hi shell me jayega — remote command se aaya
     *  ganda package naam (quote/semicolon wala) yahin ruk jayega. */
    private val PKG_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private fun validPkg(pkg: String): Boolean = PKG_REGEX.matches(pkg.trim())

    /** UI ke liye wahi check — package field se shell me kuch na ghuse. */
    fun isValidPackage(pkg: String): Boolean = validPkg(pkg)

    /** Runs a root command via Termux and returns the real result for the UI. */
    suspend fun runRoot(context: Context, cmd: String, okText: String): String {
        // shQuote zaroori hai: cmd me ' ho to su -c '...' toot kar bahar
        // ka shell command ban jata tha
        val r = TermuxHelper.runAndWait(context, "su -c ${TermuxHelper.shQuote(cmd)} 2>&1; echo EXIT:\$?")
            ?: return "Termux se jawab nahi aaya. ${TermuxHelper.lastError ?: ""} — Termux permission aur allow-external-apps check karo"
        val out = r.stdout + r.stderr
        return when {
            out.contains("EXIT:0") -> okText
            out.contains("not found") || out.contains("Permission denied") || out.contains("su:") ->
                "Root nahi hai is phone me — ye button root wale phone par hi chalega."
            else -> out.takeLast(500).ifBlank { okText }
        }
    }

    suspend fun checkRoot(context: Context): String {
        val r = TermuxHelper.runAndWait(context, "su -c id 2>&1")
            ?: return "Termux se jawab nahi aaya. ${TermuxHelper.lastError ?: ""}"
        val out = r.stdout + r.stderr
        return if (out.contains("uid=0")) "✓ Root hai — saare Root Ops chalenge"
               else "✗ Root nahi hai — Root Ops wale button is phone par nahi chalenge"
    }

    fun killApp(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'pkill -9 -f $pkg || true'")
    fun forceStop(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'am force-stop $pkg'")
    fun freezeApp(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'pkill -STOP -f $pkg || true'")
    fun unfreezeApp(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'pkill -CONT -f $pkg || true'")
    fun deprioritize(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'renice 19 -p \$(pidof $pkg) 2>/dev/null'")
    fun prioritize(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.run(context, "su -c 'renice -10 -p \$(pidof $pkg) 2>/dev/null'")
    fun limitCpu(context: Context, pkg: String, cores: Int): Boolean {
        if (!validPkg(pkg)) return false
        if (cores !in 1..8) return false
        val mask = (1 shl cores) - 1
        val hex = Integer.toHexString(mask)
        return TermuxHelper.run(context,
            "su -c 'echo $hex > /dev/cpuset/background/cpus 2>/dev/null; " +
                "pid=\$(pidof $pkg); if [ -n \"\$pid\" ]; then echo \$pid > /dev/cpuset/background/tasks; fi'")
    }
    fun listTopProcesses(context: Context): Boolean =
        TermuxHelper.runWithResult(context, "su -c 'top -b -n1 -o %CPU | head -30'")
    fun showAppProcesses(context: Context, pkg: String): Boolean =
        if (!validPkg(pkg)) false else TermuxHelper.runWithResult(context, "su -c 'ps -A -o PID,NAME,%CPU,%MEM | grep -i $pkg'")
}
