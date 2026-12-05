package com.example.devboxai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Universal file editor — Boss (2026-12-05): "Savi file ko mere app ke hi
 * andar open kar sake aur edit kar sake".
 * Text file = seedha edit + save. Binary file = hex view + strings + patch.
 */
@Composable
fun FileEditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Koi bhi file chuno") }
    var isText by remember { mutableStateOf(false) }
    var textContent by remember { mutableStateOf("") }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var hexText by remember { mutableStateOf("") }
    var offsetInput by remember { mutableStateOf("") }
    var patchInput by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }

    fun hexDump(data: ByteArray, limit: Int = 16384): String {
        val sb = StringBuilder(); val n = minOf(data.size, limit); var i = 0
        while (i < n) {
            sb.append(String.format("%08X  ", i))
            for (j in 0 until 16) {
                if (i + j < n) sb.append(String.format("%02X ", data[i + j])) else sb.append("   ")
            }
            sb.append(" ")
            for (j in 0 until 16) {
                if (i + j < n) {
                    val c = data[i + j].toInt() and 0xFF
                    sb.append(if (c in 32..126) c.toChar() else '.')
                }
            }
            sb.append('\n'); i += 16
        }
        if (data.size > limit) sb.append("... (sirf pehle $limit bytes)")
        return sb.toString()
    }

    // Security (2026-12-05): save naam me "../" ho to file Downloads/DevBox ke
    // bahar likh sakti thi — sirf simple naam allow karo.
    fun safeName(raw: String, fallback: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        return if (base.isBlank() || base == "." || base == "..") fallback else base
    }

    // Security (2026-12-05): bahut badi file puri RAM me padhne se app crash
    // (OOM) hota tha — 64 MB cap.
    fun readCapped(input: java.io.InputStream, cap: Int = 64 * 1024 * 1024): ByteArray? {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0
        while (true) {
            val n = input.read(buf); if (n < 0) break
            total += n; if (total > cap) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    suspend fun saveBytes(data: ByteArray, name: String): String = withContext(Dispatchers.IO) {
        try {
            val dir = File(
                android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                ), "DevBox"
            ).apply { mkdirs() }
            val f = File(dir, safeName(name, "edited-file"))
            if (!f.canonicalPath.startsWith(dir.canonicalPath)) return@withContext "Error: galat naam"
            f.writeBytes(data); f.absolutePath
        } catch (e: Exception) { "Error: ${e.message}" }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = "Padh raha hu..."
            val data = withContext(Dispatchers.IO) {
                try { context.contentResolver.openInputStream(uri)?.use { readCapped(it) } } catch (_: Exception) { null }
            }
            if (data == null) { status = "File padh nahi paya (ya 64 MB se badi hai)"; return@launch }
            bytes = data
            fileName = uri.lastPathSegment ?: "file"
            newName = fileName
            val printable = data.count { val c = it.toInt() and 0xFF; c in 9..13 || c in 32..126 }
            isText = data.isNotEmpty() && printable.toDouble() / data.size > 0.85 && data.size < 2_000_000
            if (isText) {
                textContent = try { String(data, Charsets.UTF_8) } catch (_: Exception) { "" }
                status = "$fileName — Text file, edit kar sakte ho"
            } else {
                hexText = hexDump(data)
                status = "$fileName — Binary file, hex me edit karo"
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("File Editor", fontSize = 20.sp)
        Spacer(Modifier.height(6.dp))
        Text(status, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) { Text("File chuno") }
        Spacer(Modifier.height(8.dp))

        if (isText) {
            OutlinedTextField(
                value = textContent, onValueChange = { textContent = it },
                label = { Text("File ka text — yahi edit karo") },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Text(hexText, fontSize = 11.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = offsetInput, onValueChange = { offsetInput = it },
                    label = { Text("Offset (hex)") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = patchInput, onValueChange = { patchInput = it },
                    label = { Text("Naye bytes (hex)") }, singleLine = true, modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val data = bytes ?: return@Button
                    val off = offsetInput.trim().removePrefix("0x").toIntOrNull(16)
                    val patch = patchInput.trim().replace(" ", "")
                    if (off == null || patch.length % 2 != 0 || patch.isEmpty()) { status = "Offset ya bytes galat hai"; return@Button }
                    val patchBytes = try {
                        ByteArray(patch.length / 2) { patch.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                    } catch (_: Exception) { status = "Bytes hex me likho"; return@Button }
                    if (off < 0 || off + patchBytes.size > data.size) { status = "Offset file se bahar hai"; return@Button }
                    val copy = data.copyOf(); patchBytes.copyInto(copy, off)
                    bytes = copy; hexText = hexDump(copy)
                    status = "Patch lag gaya — ab Save karo"
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Patch karo") }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newName, onValueChange = { newName = it },
            label = { Text("Save karne ka naam") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                scope.launch {
                    val data = if (isText) textContent.toByteArray(Charsets.UTF_8) else bytes
                    if (data == null) { status = "Pehle file chuno"; return@launch }
                    status = "Save ho gaya: ${saveBytes(data, newName)}"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save karo (Downloads/DevBox)") }
    }
}
