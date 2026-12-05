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
            val cleanIp = ip.trim()
            // IP seedha URL path me jata hai — "/" ya "?" wala input
            // dusre API raste par le ja sakta tha, sirf IP hi jaane do
            val isV4 = cleanIp.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
            val isV6 = cleanIp.contains(":") && cleanIp.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
            if (!isV4 && !isV6) return@withContext "IP nahi mila / galat IP hai"
            val text = httpGet("https://ipapi.co/$cleanIp/json/")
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
        if (pw.lowercase() in listOf("123456", "password", "12345678", "qwerty", "111111", "123123", "abc123")) {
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
            MessageDigest.getInstance(algo).digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        return "MD5: ${digest("MD5")}\nSHA-1: ${digest("SHA-1")}\nSHA-256: ${digest("SHA-256")}"
    }

    // ---------- Base64 ----------
    fun base64Encode(text: String): String =
        android.util.Base64.encodeToString(text.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)

    fun base64Decode(text: String): String = try {
        String(android.util.Base64.decode(text.trim(), android.util.Base64.NO_WRAP), Charsets.UTF_8)
    } catch (e: Exception) {
        "Decode nahi hua — galat Base64 hai"
    }

    // ---------- DNS ----------
    suspend fun dnsLookup(host: String): String = withContext(Dispatchers.IO) {
        try {
            val raw = host.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
            val clean = if (raw.count { it == ':' } == 1) raw.substringBefore(":") else raw
            // Khaali host par getAllByName localhost de deta hai — galat jawab
            if (clean.isBlank()) return@withContext "Error: hostname likho (jaise google.com)"
            val addrs = InetAddress.getAllByName(clean)
            if (addrs.isEmpty()) "Koi record nahi mila"
            else addrs.joinToString("\n") { it.hostAddress ?: "" }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- Port Check (sirf apne network/devices ke liye) ----------
    suspend fun portCheck(host: String, port: Int): String = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) return@withContext "❌ Host/port galat hai (port 1-65535 rakho)"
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

    // ---------- Scam SMS / Link Checker ----------
    fun scamCheck(text: String): String {
        val t = text.lowercase()
        val reasons = mutableListOf<String>()
        var score = 0

        val dangerWords = listOf(
            "otp", "kyc", "account band", "account block", "account suspend",
            "turant", "urgent", "immediately", "verify karo", "verify now",
            "prize", "lottery", "jeet gaye", "won", "free recharge", "cashback",
            "refund", "loan approved", "bijli bill", "electricity bill",
            "sim band", "pan update", "aadhaar update", "parcel", "customs",
            "password batao", "pin batao", "cvv", "bank account update",
            "last warning", "aaj hi", "24 ghante", "2 ghante me band"
        )
        val hits = dangerWords.filter { t.contains(it) }
        if (hits.isNotEmpty()) {
            score += hits.size * 15
            reasons.add("Shak wale shabd mile: ${hits.take(5).joinToString(", ")}")
        }
        if (t.contains("otp") || t.contains("cvv") || t.contains("pin")) {
            score += 30
            reasons.add("OTP/PIN/CVV manga ja raha hai — asli bank kabhi nahi mangta!")
        }

        val urlRegex = Regex("""https?://[^\s]+|www\.[^\s]+|[a-z0-9-]+\.(com|in|xyz|top|click|online|site|info|live|buzz)[^\s]*""")
        val urls = urlRegex.findAll(t).map { it.value }.toList()
        val shorteners = listOf("bit.ly", "tinyurl", "cutt.ly", "rb.gy", "shorturl", "t.co", "goo.gl", "is.gd", "rebrand.ly")
        for (u in urls) {
            if (shorteners.any { u.contains(it) }) {
                score += 25; reasons.add("Chhota (shortened) link hai — asli website chhupi hui hai: $u")
            }
            if (u.startsWith("http://")) {
                score += 15; reasons.add("Link HTTPS nahi hai (surakshit nahi): $u")
            }
            if (Regex("""\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}""").containsMatchIn(u)) {
                score += 25; reasons.add("Link me website ke naam ki jagah IP number hai: $u")
            }
            if (listOf(".xyz", ".top", ".click", ".buzz", ".live").any { u.contains(it) }) {
                score += 15; reasons.add("Link ka domain shak wala hai: $u")
            }
            val brands = listOf("paytm", "phonepe", "gpay", "googlepay", "sbi", "hdfc", "icici", "amazon", "flipkart", "whatsapp", "jio", "airtel", "irctc")
            if (brands.any { u.contains(it) } && (u.contains("-") || u.contains("verify") || u.contains("update") || u.contains("login") || u.contains("free"))) {
                score += 20; reasons.add("Link asli brand jaisa dikhne ki koshish kar raha hai: $u")
            }
        }

        if (text.any { it.isDigit() } && Regex("""\b[6-9]\d{9}\b""").containsMatchIn(text)) {
            score += 10
            reasons.add("Message me mobile number diya hai — bank/company aise number nahi dete")
        }

        val verdict = when {
            score >= 50 -> "🚨 FRAUD lagta hai — link mat kholo, reply mat karo, number block karo!"
            score >= 25 -> "⚠ SAVDHAAN — shak hai. Link kholne se pehle socho, OTP bilkul mat do."
            else -> "✅ Theek lagta hai — phir bhi anjaan link par OTP/password kabhi mat do."
        }
        return verdict + if (reasons.isEmpty()) "" else "\n\nWajah:\n" + reasons.joinToString("\n") { "• $it" }
    }

    // ---------- Password Leak Check (HaveIBeenPwned, k-anonymity) ----------
    suspend fun passwordLeakCheck(pw: String): String = withContext(Dispatchers.IO) {
        try {
            if (pw.isEmpty()) return@withContext "Password likho pehle"
            val sha1 = MessageDigest.getInstance("SHA-1").digest(pw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02X".format(it) }
            val prefix = sha1.substring(0, 5)
            val suffix = sha1.substring(5)
            // Sirf pehle 5 characters jate hain — poora password kabhi nahi jata
            val resp = httpGet("https://api.pwnedpasswords.com/range/$prefix")
            val count = resp.lineSequence()
                .map { it.split(":") }
                .firstOrNull { it.size == 2 && it[0].trim() == suffix }
                ?.get(1)?.trim()?.toLongOrNull() ?: 0L
            if (count > 0) "🚨 Ye password $count baar leak ho chuka hai! Turant badlo, kahin use mat karo."
            else "✅ Ye password kisi bade leak me nahi mila. Phir bhi har jagah alag password rakho."
        } catch (e: Exception) {
            "Error: ${e.message} (internet check karo)"
        }
    }

    // ---------- Email / Gmail Leak Check (XposedOrNot, free API) ----------
    suspend fun emailBreachCheck(email: String): String = withContext(Dispatchers.IO) {
        try {
            val clean = email.trim().lowercase()
            if (!clean.contains("@") || !clean.contains(".")) return@withContext "Sahi email likho (jaise naam@gmail.com)"
            val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
            val resp = httpGet("https://api.xposedornot.com/v1/check-email/$encoded")
            val j = JSONObject(resp)
            if (j.has("Error")) return@withContext "✅ Ye email kisi bade data leak me nahi mila."
            val arr = j.optJSONArray("breaches")?.optJSONArray(0)
            if (arr == null || arr.length() == 0) return@withContext "✅ Ye email kisi bade data leak me nahi mila."
            val names = (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            buildString {
                appendLine("🚨 Ye email ${names.size} data leak(s) me mila hai:")
                names.take(30).forEach { appendLine("• $it") }
                if (names.size > 30) appendLine("… aur ${names.size - 30} aur")
                append("Salah: in websites par password badlo, har jagah alag password rakho, 2-step verification ON karo.")
            }
        } catch (e: Exception) {
            "Error: ${e.message} (internet check karo)"
        }
    }

    // ---------- App Permission Audit ----------
    @SuppressLint("QueryPermissionsNeeded")
    suspend fun appPermissionAudit(context: Context): String = withContext(Dispatchers.IO) {
        // Saare apps ki list lena bhaari kaam hai — Main thread par ANR hota tha
        try {
            val pm = context.packageManager
            val pkgs = pm.getInstalledPackages(android.content.pm.PackageManager.GET_PERMISSIONS)
            val risky = mapOf(
                android.Manifest.permission.READ_SMS to "SMS padhna",
                android.Manifest.permission.RECEIVE_SMS to "SMS aana dekhna",
                android.Manifest.permission.READ_CALL_LOG to "Call log",
                android.Manifest.permission.RECORD_AUDIO to "Mic",
                android.Manifest.permission.CAMERA to "Camera",
                android.Manifest.permission.ACCESS_FINE_LOCATION to "Location",
                android.Manifest.permission.READ_CONTACTS to "Contacts",
                android.Manifest.permission.SEND_SMS to "SMS bhejna"
            )
            val flagged = mutableListOf<Pair<String, List<String>>>()
            for (p in pkgs) {
                val isSystem = (p.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
                if (isSystem) continue
                val perms = p.requestedPermissions?.toList() ?: continue
                val hits = risky.keys.filter { perms.contains(it) }.map { risky[it]!! }
                if (hits.size >= 3) {
                    val label = try { pm.getApplicationLabel(p.applicationInfo!!).toString() } catch (_: Exception) { p.packageName }
                    flagged.add(label to hits)
                }
            }
            if (flagged.isEmpty()) "✓ Koi app zyada khatarnak permissions ke saath nahi mila."
            else buildString {
                appendLine("⚠ In apps ke paas bahut permissions hain — jo kaam ke nahi, hata do:")
                flagged.sortedByDescending { it.second.size }.take(20).forEach {
                    appendLine("• ${it.first}: ${it.second.joinToString(", ")}")
                }
            }.trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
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
