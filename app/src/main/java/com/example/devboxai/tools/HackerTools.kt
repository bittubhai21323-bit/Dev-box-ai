package com.example.devboxai.tools

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.example.devboxai.call.PhoneLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Mini Hacker Toolkit — seekhne aur apne phone/network ki jaanch ke liye.
 * Saare tools legal/educational hain: apni jaankari check karna, apne
 * network ko test karna. Dusro ke account/phone hack karne ka koi tool
 * isme nahi hai.
 */
object HackerTools {

    // ---------- IP Lookup ----------
    suspend fun myPublicIp(): String = withContext(Dispatchers.IO) {
        try {
            val text = httpGet("https://api.ipify.org?format=json")
            JSONObject(text).optString("ip", "nahi mila")
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    suspend fun ipLookup(ip: String): String = withContext(Dispatchers.IO) {
        try {
            val text = httpGet("https://ipapi.co/${ip.trim()}/json/")
            val j = JSONObject(text)
            if (j.has("error")) return@withContext "IP nahi mila / galat IP hai"
            buildString {
                appendLine("IP: ${j.optString("ip")}")
                appendLine("Sheher: ${j.optString("city")}")
                appendLine("State: ${j.optString("region")}")
                appendLine("Country: ${j.optString("country_name")}")
                appendLine("ISP/Company: ${j.optString("org")}")
                append("Note: Ye sirf sheher-level andaza hai, exact location nahi.")
            }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- Number Info ----------
    fun numberInfo(number: String): String {
        val loc = PhoneLocation.locationFor(number)
        val digits = number.filter { it.isDigit() }
        val type = when {
            digits.length >= 11 && digits.startsWith("0") -> "Landline"
            digits.length >= 10 -> "Mobile"
            else -> "Unknown"
        }
        return "Number: $number\nType: $type\nCircle/State: $loc\nNote: Number port ho gaya ho to purana state dikhega."
    }

    // ---------- Password ----------
    fun passwordStrength(pw: String): String {
        if (pw.isEmpty()) return "Password likho pehle"
        var score = 0
        val tips = mutableListOf<String>()
        if (pw.length >= 8) score += 20 else tips.add("Kam se kam 8 characters rakho")
        if (pw.length >= 12) score += 15
        if (pw.any { it.isLowerCase() }) score += 10 else tips.add("Chhote akshar (a-z) jodo")
        if (pw.any { it.isUpperCase() }) score += 15 else tips.add("Bade akshar (A-Z) jodo")
        if (pw.any { it.isDigit() }) score += 15 else tips.add("Number (0-9) jodo")
        if (pw.any { !it.isLetterOrDigit() }) score += 20 else tips.add("Symbol (!@#$) jodo")
        if (pw.lowercase() in listOf("123456", "password", "12345678", "qwerty", "111111", "123123", "abc123", "boss12345")) {
            score = 5; tips.add("Ye bahut common password hai, turant badlo!")
        }
        val level = when {
            score >= 80 -> "💪 Bahut strong"
            score >= 60 -> "👍 Strong"
            score >= 40 -> "😐 Medium"
            else -> "⚠ Kamzor"
        }
        return "Strength: $score/100 — $level" +
            if (tips.isEmpty()) "" else "\nTips: " + tips.joinToString("; ")
    }

    fun generatePassword(length: Int, symbols: Boolean): String {
        val lower = "abcdefghjkmnpqrstuvwxyz"
        val upper = "ABCDEFGHJKMNPQRSTUVWXYZ"
        val digits = "23456789"
        val sym = "!@#$%&*?"
        val all = lower + upper + digits + if (symbols) sym else ""
        val rnd = SecureRandom()
        return (1..length.coerceIn(6, 32)).map { all[rnd.nextInt(all.length)] }.joinToString("")
    }

    // ---------- Hash ----------
    fun hash(text: String): String {
        fun digest(algo: String): String =
            MessageDigest.getInstance(algo).digest(text.toByteArray())
                .joinToString("") { "%02x".format(it) }
        return "MD5: ${digest("MD5")}\nSHA-1: ${digest("SHA-1")}\nSHA-256: ${digest("SHA-256")}"
    }

    // ---------- Base64 ----------
    fun base64Encode(text: String): String =
        android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP)

    fun base64Decode(text: String): String = try {
        String(android.util.Base64.decode(text.trim(), android.util.Base64.NO_WRAP))
    } catch (e: Exception) {
        "Decode nahi hua — galat Base64 hai"
    }

    // ---------- DNS ----------
    suspend fun dnsLookup(host: String): String = withContext(Dispatchers.IO) {
        try {
            val clean = host.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
            val addrs = InetAddress.getAllByName(clean)
            if (addrs.isEmpty()) "Koi record nahi mila"
            else addrs.joinToString("\n") { it.hostAddress ?: "" }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- Port Check (sirf apne network/devices ke liye) ----------
    suspend fun portCheck(host: String, port: Int): String = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(host.trim(), port), 3000)
            }
            "✅ Port $port OPEN hai ($host)"
        } catch (e: Exception) {
            "❌ Port $port band / jawab nahi ($host)"
        }
    }

    // ---------- WiFi ----------
    @SuppressLint("MissingPermission")
    fun wifiInfo(context: Context): String {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) return "WiFi band hai — pehle WiFi ON karo"
            val info = wm.connectionInfo
            val sb = StringBuilder()
            val ssid = info?.ssid?.trim('"') ?: "?"
            sb.appendLine("Connected: $ssid")
            sb.appendLine("Signal: ${info?.rssi ?: "?"} dBm")
            sb.appendLine("Speed: ${info?.linkSpeed ?: "?"} Mbps")
            val ip = info?.ipAddress ?: 0
            if (ip != 0) sb.appendLine("Phone IP: ${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}")
            @Suppress("DEPRECATION")
            val results = wm.scanResults
            if (results.isNullOrEmpty()) {
                sb.append("Aas-paas ke networks nahi dikhe (Location ON karke phir try karo)")
            } else {
                sb.appendLine("Aas-paas ${results.size} networks:")
                results.sortedByDescending { it.level }.take(15).forEach {
                    sb.appendLine("• ${it.SSID} (${it.level} dBm) ${if (it.capabilities.contains("WPA") || it.capabilities.contains("WEP")) "🔒" else "⚠ OPEN"}")
                }
            }
            sb.toString().trim()
        } catch (e: Exception) {
            "Error: ${e.message} (Location permission/ON check karo)"
        }
    }

    // ---------- Device Security Audit ----------
    fun securityAudit(context: Context): String {
        val sb = StringBuilder()
        try {
            val devOptions = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
            sb.appendLine(if (devOptions) "⚠ Developer Options ON hai" else "✓ Developer Options OFF hai")
            val adb = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
            sb.appendLine(if (adb) "⚠ USB Debugging ON hai — kaam na ho to band rakho" else "✓ USB Debugging OFF hai")
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
            sb.appendLine(if (km.isDeviceSecure) "✓ Screen lock (PIN/pattern) laga hai" else "⚠ Screen lock nahi hai — PIN lagao!")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val canInstall = context.packageManager.canRequestPackageInstalls()
                sb.appendLine(if (canInstall) "⚠ DevBox ko APK install permission hai (update ke liye zaroori)" else "✓ Unknown apps install band hai")
            }
            val unknown = Settings.Secure.getInt(context.contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1
            sb.appendLine(if (unknown) "⚠ Unknown sources ON hai — anjaan APK se savdhaan" else "✓ Unknown sources OFF hai")
        } catch (e: Exception) {
            sb.appendLine("Error: ${e.message}")
        }
        return sb.toString().trim()
    }

    // ---------- HTTP helper ----------
    private fun httpGet(urlStr: String): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "DevBoxAI/13")
        return try {
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
