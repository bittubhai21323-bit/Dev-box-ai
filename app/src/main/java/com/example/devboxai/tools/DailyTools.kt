package com.example.devboxai.tools

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Roz ke tools — QR, text, converter, network test, file hash, device info.
 */
object DailyTools {

    // ---------- QR Generator ----------
    suspend fun qrBitmap(text: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.qrserver.com/v1/create-qr-code/?size=512x512&margin=16&data=" +
                URLEncoder.encode(text, "UTF-8")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            try {
                BitmapFactory.decodeStream(conn.inputStream)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Text Tools ----------
    fun textStats(text: String): String {
        val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
        val lines = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
        return "Characters: ${text.length}\nWords: $words\nLines: $lines"
    }

    fun textTransform(text: String, mode: String): String = when (mode) {
        "upper" -> text.uppercase()
        "lower" -> text.lowercase()
        "title" -> text.split(" ").joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        "reverse" -> text.reversed()
        "spaces" -> text.replace(Regex("[ \\t]+"), " ").trim()
        "duplines" -> text.lines().distinct().joinToString("\n")
        else -> text
    }

    // ---------- Number Converter (Binary/Hex/Decimal/Octal) ----------
    fun convertNumber(input: String, fromBase: Int): String {
        return try {
            val clean = input.trim().removePrefix("0x").removePrefix("0b")
            val value = clean.toLong(fromBase)
            "Decimal: $value\nBinary: ${value.toString(2)}\nOctal: ${value.toString(8)}\nHex: ${value.toString(16).uppercase()}"
        } catch (e: Exception) {
            "Galat number hai — base $fromBase me sirf sahi digits do"
        }
    }

    // ---------- Subnet Calculator ----------
    fun subnetCalc(ipCidr: String): String {
        return try {
            val parts = ipCidr.trim().split("/")
            val ip = parts[0]
            val cidr = if (parts.size > 1) parts[1].toInt() else 24
            if (cidr !in 0..32) return "CIDR 0-32 ke beech rakho"
            val octets = ip.split(".").map { it.toInt() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return "IP galat hai (jaise 192.168.1.5/24)"
            val ipLong = octets.fold(0L) { acc, o -> (acc shl 8) or o.toLong() }
            val mask = if (cidr == 0) 0L else (0xFFFFFFFFL shl (32 - cidr)) and 0xFFFFFFFFL
            val network = ipLong and mask
            val broadcast = network or (mask.inv() and 0xFFFFFFFFL)
            val hosts = if (cidr >= 31) 0 else (1L shl (32 - cidr)) - 2
            fun toIp(v: Long) = "${(v shr 24) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 8) and 0xFF}.${v and 0xFF}"
            "Network: ${toIp(network)}\nBroadcast: ${toIp(broadcast)}\nSubnet Mask: ${toIp(mask)}\nPehla host: ${toIp(network + 1)}\nAakhri host: ${toIp(broadcast - 1)}\nTotal hosts: $hosts"
        } catch (e: Exception) {
            "Galat format — jaise: 192.168.1.5/24"
        }
    }

    // ---------- JWT Decoder ----------
    fun jwtDecode(token: String): String {
        return try {
            val parts = token.trim().split(".")
            if (parts.size < 2) return "Ye JWT token nahi lagta (2-3 hisse hote hain, dot se alag)"
            fun decode(part: String): String {
                val bytes = android.util.Base64.decode(part, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
                return JSONObject(String(bytes)).toString(2)
            }
            "HEADER:\n${decode(parts[0])}\n\nPAYLOAD:\n${decode(parts[1])}\n\nNote: Signature check nahi hua — sirf padha gaya hai."
        } catch (e: Exception) {
            "Decode nahi hua — token galat hai"
        }
    }

    // ---------- URL Encode/Decode ----------
    fun urlEncode(text: String): String = URLEncoder.encode(text, "UTF-8")
    fun urlDecode(text: String): String = try {
        java.net.URLDecoder.decode(text, "UTF-8")
    } catch (e: Exception) {
        "Decode nahi hua"
    }

    // ---------- Ping ----------
    suspend fun ping(host: String): String = withContext(Dispatchers.IO) {
        try {
            val clean = host.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
            val proc = ProcessBuilder("/system/bin/ping", "-c", "4", clean)
                .redirectErrorStream(true).start()
            val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
            proc.waitFor()
            out.lines().filter { it.contains("time=") || it.contains("packets") || it.contains("min/avg") }
                .joinToString("\n").ifBlank { out.take(400) }
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- Speed Test ----------
    suspend fun speedTest(): String = withContext(Dispatchers.IO) {
        try {
            val bytes = 5_000_000
            val url = URL("https://speed.cloudflare.com/__down?bytes=$bytes")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            val start = System.currentTimeMillis()
            var total = 0L
            conn.inputStream.use { input ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                }
            }
            conn.disconnect()
            val secs = (System.currentTimeMillis() - start) / 1000.0
            val mbps = (total * 8) / (secs * 1_000_000)
            "Download speed: ${"%.1f".format(mbps)} Mbps\n(${total / 1_000_000} MB in ${"%.1f".format(secs)} sec)"
        } catch (e: Exception) {
            "Error: ${e.message} (internet check karo)"
        }
    }

    // ---------- File Hash (APK verify ke liye) ----------
    suspend fun fileHash(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val md5 = MessageDigest.getInstance("MD5")
            val sha256 = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    md5.update(buf, 0, n)
                    sha256.update(buf, 0, n)
                    size += n
                }
            } ?: return@withContext "File khul nahi payi"
            fun hex(d: MessageDigest) = d.digest().joinToString("") { "%02x".format(it) }
            "Size: ${size / 1024} KB\nMD5: ${hex(md5)}\nSHA-256: ${hex(sha256)}"
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    // ---------- MAC Vendor Lookup ----------
    suspend fun macLookup(mac: String): String = withContext(Dispatchers.IO) {
        try {
            val clean = mac.trim()
            val conn = URL("https://api.macvendors.com/${URLEncoder.encode(clean, "UTF-8")}")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "DevBoxAI/15")
            try {
                val text = BufferedReader(InputStreamReader(conn.inputStream)).readText()
                "Company: $text"
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            "Nahi mila — MAC galat hai ya company list me nahi hai"
        }
    }

    // ---------- Device Info ----------
    fun deviceInfo(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val stat = StatFs(context.filesDir.path)
        val totalGb = stat.totalBytes / 1_000_000_000
        val freeGb = stat.availableBytes / 1_000_000_000
        return buildString {
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("RAM: ${mem.totalMem / 1_000_000_000} GB total, ${mem.availMem / 1_000_000_000} GB free")
            appendLine("Storage: $totalGb GB total, $freeGb GB free")
            appendLine("CPU: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}")
            append("Build: ${Build.DISPLAY}")
        }
    }
}
