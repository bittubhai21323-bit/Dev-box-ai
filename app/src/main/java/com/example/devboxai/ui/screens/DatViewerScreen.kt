package com.example.devboxai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.devboxai.DevBoxApp
import com.example.devboxai.SettingsStore
import com.example.devboxai.ai.ConversationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * .dat file viewer — Boss (2026-12-05): ".dat file ko read kar sake, usme
 * kya likha hai aur uska use kya hai".
 * Format pehchan (text/JSON/SQLite/ZIP/binary), andar ka text/strings,
 * aur AI se Hindi me samjhaya hua matlab.
 */
@Composable
fun DatViewerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Rotation par analysis/AI jawab na khoye — saveable rakho (busy nahi)
    var status by rememberSaveable { mutableStateOf(".dat file chuno") }
    var contentText by rememberSaveable { mutableStateOf("") }
    var aiText by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var summaryForAi by rememberSaveable { mutableStateOf("") }

    fun stringsOf(data: ByteArray, minLen: Int = 4, max: Int = 300): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder()
        for (b in data) {
            val c = b.toInt() and 0xFF
            if (c in 32..126) cur.append(c.toChar()) else {
                if (cur.length >= minLen) out.add(cur.toString())
                cur.setLength(0)
                if (out.size >= max) break
            }
        }
        if (cur.length >= minLen) out.add(cur.toString())
        return out
    }

    fun analyze(data: ByteArray, name: String): Pair<String, String> {
        val head = data.take(16).joinToString(" ") { String.format("%02X", it) }
        val printable = data.count { val c = it.toInt() and 0xFF; c in 9..13 || c in 32..126 }
        val ratio = if (data.isEmpty()) 0.0 else printable.toDouble() / data.size
        val isSqlite = data.size > 16 && String(data.copyOfRange(0, 15), Charsets.US_ASCII).startsWith("SQLite format 3")
        val isZip = data.size > 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte()
        val text = try { String(data, Charsets.UTF_8) } catch (_: Exception) { "" }
        val trimmed = text.trim()
        val isJson = trimmed.startsWith("{") || trimmed.startsWith("[")
        val kind = when {
            isSqlite -> "SQLite Database (.dat ke andar database hai)"
            isZip -> "ZIP Archive (andar files band hain)"
            isJson -> "JSON Data"
            ratio > 0.85 -> "Text File"
            else -> "Binary Data (machine format)"
        }
        val sb = StringBuilder()
        sb.append("File: $name\nSize: ${data.size} bytes\nType: $kind\nPehle bytes: $head\n\n")
        val aiSummary = StringBuilder()
        aiSummary.append("File name: $name, size ${data.size} bytes, detected type: $kind.\n")
        when {
            isJson || ratio > 0.85 -> {
                val show = text.take(6000)
                sb.append("== Andar likha hai ==\n").append(show)
                aiSummary.append("Content sample:\n").append(text.take(2500))
            }
            else -> {
                val strs = stringsOf(data)
                sb.append("== Andar ke readable words (strings) ==\n")
                strs.forEach { sb.append(it).append('\n') }
                aiSummary.append("Readable strings inside:\n").append(strs.take(80).joinToString("\n"))
            }
        }
        return sb.toString() to aiSummary.toString()
    }

    // Security (2026-12-05): bahut badi file puri RAM me padhne se OOM crash — 64 MB cap.
    fun readCapped(input: java.io.InputStream, cap: Int = 64 * 1024 * 1024): ByteArray? {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0
        while (true) {
            val n = input.read(buf); if (n < 0) break
            total += n; if (total > cap) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = "Padh raha hu..."
            val data = withContext(Dispatchers.IO) {
                try { context.contentResolver.openInputStream(uri)?.use { readCapped(it) } } catch (_: Exception) { null }
            }
            if (data == null) { status = "File padh nahi paya (ya 64 MB se badi hai)"; return@launch }
            val name = uri.lastPathSegment ?: "file.dat"
            val (shown, aiSum) = withContext(Dispatchers.Default) { analyze(data, name) }
            contentText = shown; summaryForAi = aiSum; aiText = ""
            status = "$name — ${data.size} bytes"
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(".dat Viewer", fontSize = 20.sp)
        Spacer(Modifier.height(6.dp))
        Text(status, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) { Text(".dat file chuno") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (summaryForAi.isBlank()) { status = "Pehle file chuno"; return@Button }
                busy = true
                scope.launch {
                    try {
                        val prompt = "Ek .dat file ki jaankari ye hai:\n$summaryForAi\n\n" +
                            "Hindi me simple shabdon me batao: (1) is file me kya likha/data hai, " +
                            "(2) ye kis kaam aati hogi (iska use kya hai), (3) koi khaas baat dikhe to wo bhi."
                        aiText = try {
                            val app = context.applicationContext as DevBoxApp
                            val store = SettingsStore(context)
                            ConversationEngine(app.db.chatDao(), { store.openAiKey }, { context }).askAiRaw(prompt)
                        }
                        catch (e: Exception) { "AI jawab nahi de paya: ${e.message}" }
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "AI soch raha hai..." else "AI se samjhao — kya hai, kis kaam ka hai") }
        if (aiText.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("AI ki samajh:", fontSize = 15.sp)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Text(aiText, fontSize = 13.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("File ke andar:", fontSize = 15.sp)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Text(contentText, fontSize = 12.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}
