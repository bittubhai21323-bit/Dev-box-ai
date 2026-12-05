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
 * .so (native library) editor — Boss (2026-12-05): "Dev box me .so file ko
 * edit karne bala feature bhi add kar do".
 * Hex view + strings list + offset par byte patch + nayi copy save.
 */
@Composable
fun SoEditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var status by remember { mutableStateOf(".so file chuno") }
    var hexText by remember { mutableStateOf("") }
    var stringsText by remember { mutableStateOf("") }
    var offsetInput by remember { mutableStateOf("") }
    var patchInput by remember { mutableStateOf("") }

    fun hexDump(data: ByteArray, limit: Int = 8192): String {
        val sb = StringBuilder()
        val n = minOf(data.size, limit)
        var i = 0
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
            sb.append('\n')
            i += 16
        }
        if (data.size > limit) sb.append("... (sirf pehle $limit bytes dikhaye)")
        return sb.toString()
    }

    fun extractStrings(data: ByteArray, minLen: Int = 5): String {
        val sb = StringBuilder()
        val cur = StringBuilder()
        var count = 0
        for (b in data) {
            val c = b.toInt() and 0xFF
            if (c in 32..126) cur.append(c.toChar()) else {
                if (cur.length >= minLen) { sb.append(cur).append('\n'); count++ }
                cur.setLength(0)
                if (count >= 400) { sb.append("... (400 strings tak)"); break }
            }
        }
        if (cur.length >= minLen) sb.append(cur).append('\n')
        return sb.toString()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = "Padh raha hu..."
            val data = withContext(Dispatchers.IO) {
                try { context.contentResolver.openInputStream(uri)?.readBytes() } catch (_: Exception) { null }
            }
            if (data == null) { status = "File padh nahi paya"; return@launch }
            bytes = data
            fileName = uri.lastPathSegment ?: "file.so"
            hexText = hexDump(data)
            stringsText = extractStrings(data)
            status = "$fileName — ${data.size} bytes"
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(".so Editor", fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        Text(status, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
            Text(".so file chuno")
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = offsetInput, onValueChange = { offsetInput = it },
                label = { Text("Offset (hex, jaise 1A40)") }, singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = patchInput, onValueChange = { patchInput = it },
                label = { Text("Naye bytes (hex)") }, singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val data = bytes ?: return@Button
                    val off = offsetInput.trim().removePrefix("0x").toIntOrNull(16)
                    val patch = patchInput.trim().replace(" ", "")
                    if (off == null || patch.length % 2 != 0 || patch.isEmpty()) {
                        status = "Offset ya bytes galat hai"; return@Button
                    }
                    val patchBytes = try {
                        ByteArray(patch.length / 2) { patch.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                    } catch (_: Exception) { status = "Bytes hex me likho"; return@Button }
                    if (off < 0 || off + patchBytes.size > data.size) {
                        status = "Offset file se bahar hai"; return@Button
                    }
                    val copy = data.copyOf()
                    patchBytes.copyInto(copy, off)
                    bytes = copy
                    hexText = hexDump(copy)
                    status = "Patch lag gaya offset ${offsetInput} par — ab Save karo"
                },
                modifier = Modifier.weight(1f)
            ) { Text("Patch karo") }
            Button(
                onClick = {
                    val data = bytes ?: return@Button
                    scope.launch {
                        val out = withContext(Dispatchers.IO) {
                            try {
                                val dir = File(
                                    android.os.Environment.getExternalStoragePublicDirectory(
                                        android.os.Environment.DIRECTORY_DOWNLOADS
                                    ), "DevBox"
                                ).apply { mkdirs() }
                                val f = File(dir, fileName.ifBlank { "edited.so" })
                                f.writeBytes(data); f.absolutePath
                            } catch (e: Exception) { "Error: ${e.message}" }
                        }
                        status = "Save ho gaya: $out"
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Save karo") }
        }
        Spacer(Modifier.height(12.dp))
        Text("Hex View", fontSize = 15.sp)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Text(hexText, fontSize = 11.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
        Spacer(Modifier.height(8.dp))
        Text("Strings", fontSize = 15.sp)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Text(stringsText, fontSize = 12.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
        }
    }
}
