package com.example.devboxai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * .so (native library) editor — Boss (2026-12-05).
 * ELF parse: header info, sections, symbols (functions), strings with
 * offsets, hex view, byte patch, save. Sab phone par hi padhta hai.
 */
@Composable
fun SoEditorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Typed inputs + tab rotation par bache rahein; bade parsed texts aur
    // bytes bundle me nahi ja sakte, wo remember hi rahenge (rotation ke
    // baad file dobara chunni padegi).
    var fileName by rememberSaveable { mutableStateOf("") }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var status by rememberSaveable { mutableStateOf(".so file chuno") }
    var tab by rememberSaveable { mutableStateOf(0) } // 0 Info 1 Sections 2 Symbols 3 Strings 4 Hex
    var infoText by remember { mutableStateOf("") }
    var sectionsText by remember { mutableStateOf("") }
    var symbolsText by remember { mutableStateOf("") }
    var stringsText by remember { mutableStateOf("") }
    var hexText by remember { mutableStateOf("") }
    var searchInput by rememberSaveable { mutableStateOf("") }
    var offsetInput by rememberSaveable { mutableStateOf("") }
    var patchInput by rememberSaveable { mutableStateOf("") }

    fun hexDump(data: ByteArray, limit: Int = 16384): String {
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
            sb.append('\n'); i += 16
        }
        if (data.size > limit) sb.append("... (sirf pehle $limit bytes)")
        return sb.toString()
    }

    fun extractStrings(data: ByteArray, minLen: Int = 5): String {
        val sb = StringBuilder(); val cur = StringBuilder(); var start = 0; var count = 0
        for (idx in data.indices) {
            val c = data[idx].toInt() and 0xFF
            if (c in 32..126) { if (cur.isEmpty()) start = idx; cur.append(c.toChar()) } else {
                if (cur.length >= minLen) {
                    sb.append(String.format("%08X  %s\n", start, cur)); count++
                    if (count >= 600) { sb.append("... (600 strings tak)"); break }
                }
                cur.setLength(0)
            }
        }
        return sb.toString()
    }

    /** ELF header + sections + dynamic symbols parse karta hai. */
    fun parseElf(data: ByteArray): Triple<String, String, String> {
        if (data.size < 64 || data[0] != 0x7F.toByte() || data[1] != 'E'.code.toByte() ||
            data[2] != 'L'.code.toByte() || data[3] != 'F'.code.toByte()
        ) return Triple("Ye ELF (.so) file nahi lagti", "", "")
        val is64 = data[4] == 2.toByte()
        val little = data[5] == 1.toByte()
        val bb = ByteBuffer.wrap(data).order(if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
        val machine = bb.getShort(18).toInt() and 0xFFFF
        val machineName = when (machine) {
            0xB7 -> "ARM64 (aarch64)"; 0x28 -> "ARM (32-bit)"; 0x3E -> "x86-64"; 0x03 -> "x86"; else -> "code $machine"
        }
        val type = bb.getShort(16).toInt() and 0xFFFF
        val typeName = when (type) { 3 -> "Shared object (.so)"; 2 -> "Executable"; 1 -> "Relocatable"; else -> "type $type" }
        val shoff: Long; val shentsize: Int; val shnum: Int; val shstrndx: Int
        if (is64) {
            shoff = bb.getLong(40); shentsize = bb.getShort(58).toInt() and 0xFFFF
            shnum = bb.getShort(60).toInt() and 0xFFFF; shstrndx = bb.getShort(62).toInt() and 0xFFFF
        } else {
            shoff = (bb.getInt(32).toLong() and 0xFFFFFFFFL); shentsize = bb.getShort(46).toInt() and 0xFFFF
            shnum = bb.getShort(48).toInt() and 0xFFFF; shstrndx = bb.getShort(50).toInt() and 0xFFFF
        }
        val info = "Format: ELF ${if (is64) "64-bit" else "32-bit"}\nType: $typeName\nCPU: $machineName\n" +
            "Endian: ${if (little) "Little" else "Big"}\nSize: ${data.size} bytes\nSections: $shnum"

        fun shField(sec: Int, field64: Int, field32: Int, size: Int): Long {
            val base = shoff + sec.toLong() * shentsize
            return if (is64) {
                when (size) { 8 -> bb.getLong((base + field64).toInt()); 4 -> bb.getInt((base + field64).toInt()).toLong() and 0xFFFFFFFFL; else -> bb.getShort((base + field64).toInt()).toLong() and 0xFFFF }
            } else {
                when (size) { 8, 4 -> bb.getInt((base + field32).toInt()).toLong() and 0xFFFFFFFFL; else -> bb.getShort((base + field32).toInt()).toLong() and 0xFFFF }
            }
        }
        fun cstr(off: Long): String {
            if (off < 0 || off >= data.size) return ""
            val sb = StringBuilder(); var i = off.toInt()
            while (i < data.size && data[i] != 0.toByte()) { sb.append(data[i].toInt().toChar()); i++ }
            return sb.toString()
        }
        // section name string table
        val shstrOff = if (shstrndx in 0 until shnum) shField(shstrndx, 24, 16, if (is64) 8 else 4) else 0L
        val sections = StringBuilder()
        var dynsymSec = -1; var dynstrSec = -1; var symtabSec = -1; var strtabSec = -1
        for (s in 0 until shnum) {
            val nameOff = shField(s, 0, 0, 4)
            val name = cstr(shstrOff + nameOff)
            val secType = shField(s, 4, 4, 4).toInt()
            val secOff = shField(s, 24, 16, if (is64) 8 else 4)
            val secSize = shField(s, 32, 20, if (is64) 8 else 4)
            sections.append(String.format("%-22s type=%-3d offset=%08X size=%d\n", name.ifBlank { "(no name)" }, secType, secOff, secSize))
            when (name) {
                ".dynsym" -> dynsymSec = s; ".dynstr" -> dynstrSec = s
                ".symtab" -> symtabSec = s; ".strtab" -> strtabSec = s
            }
        }
        // symbols
        val symbols = StringBuilder()
        fun dumpSymbols(secIdx: Int, strIdx: Int, label: String) {
            if (secIdx < 0 || strIdx < 0) return
            val secOff = shField(secIdx, 24, 16, if (is64) 8 else 4)
            val secSize = shField(secIdx, 32, 20, if (is64) 8 else 4)
            val entSize = shField(secIdx, 56, 36, if (is64) 8 else 4)
            val strOff = shField(strIdx, 24, 16, if (is64) 8 else 4)
            if (entSize <= 0) return
            val count = (secSize / entSize).toInt()
            symbols.append("== $label ($count) ==\n")
            var shown = 0
            for (i in 0 until count) {
                val base = secOff + i.toLong() * entSize
                val nameIdx = bb.getInt(base.toInt()).toLong() and 0xFFFFFFFFL
                val name = cstr(strOff + nameIdx)
                if (name.isBlank()) continue
                val addr: Long; val size: Long
                if (is64) { addr = bb.getLong((base + 8).toInt()); size = bb.getLong((base + 16).toInt()) }
                else { addr = bb.getInt((base + 4).toInt()).toLong() and 0xFFFFFFFFL; size = bb.getInt((base + 8).toInt()).toLong() and 0xFFFFFFFFL }
                symbols.append(String.format("%08X  size=%-6d %s\n", addr, size, name))
                if (++shown >= 800) { symbols.append("... (800 symbols tak)\n"); break }
            }
        }
        dumpSymbols(dynsymSec, dynstrSec, "Dynamic Symbols")
        dumpSymbols(symtabSec, strtabSec, "Symbols")
        if (symbols.isEmpty()) symbols.append("Symbols nahi mile (stripped .so ho sakti hai)")
        return Triple(info, sections.toString(), symbols.toString())
    }

    // Security (2026-12-05): save naam traversal + badi file OOM rokna.
    fun safeName(raw: String, fallback: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        return if (base.isBlank() || base == "." || base == "..") fallback else base
    }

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
            bytes = data
            fileName = uri.lastPathSegment ?: "file.so"
            // Security (2026-12-05): kharab/malformed ELF par parser crash
            // ho sakta tha (galat offsets) — try/catch se app bachega.
            // Strings/hex bhi Default par — 64MB file par main thread jam
            // ho jata tha.
            val parsed = withContext(Dispatchers.Default) {
                val triple = try { parseElf(data) } catch (_: Exception) { Triple("ELF parse error — file kharab lagti hai", "", "") }
                Triple(triple, extractStrings(data), hexDump(data))
            }
            infoText = parsed.first.first; sectionsText = parsed.first.second; symbolsText = parsed.first.third
            stringsText = parsed.second
            hexText = parsed.third
            status = "$fileName — ${data.size} bytes"
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(".so Editor", fontSize = 20.sp)
        Spacer(Modifier.height(6.dp))
        Text(status, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { picker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) { Text(".so file chuno") }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Info", "Sections", "Symbols", "Strings", "Hex").forEachIndexed { idx, label ->
                FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(label, fontSize = 12.sp) })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = searchInput, onValueChange = { searchInput = it },
            label = { Text("Search (symbols/strings me dhundo)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        val shown = when (tab) {
            0 -> infoText; 1 -> sectionsText; 2 -> symbolsText; 3 -> stringsText; else -> hexText
        }
        // Har recomposition par poora text filter na ho — sirf badlav par karo
        val filtered = remember(shown, searchInput) {
            if (searchInput.isBlank()) shown
            else shown.lines().filter { it.contains(searchInput, ignoreCase = true) }.joinToString("\n")
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Text(filtered, fontSize = 12.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val data = bytes
                    if (data == null) { status = "Pehle .so file chuno"; return@Button }
                    val off = offsetInput.trim().removePrefix("0x").toIntOrNull(16)
                    val patch = patchInput.trim().replace(" ", "")
                    if (off == null || patch.length % 2 != 0 || patch.isEmpty()) { status = "Offset ya bytes galat hai"; return@Button }
                    val patchBytes = try {
                        ByteArray(patch.length / 2) { patch.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                    } catch (_: Exception) { status = "Bytes hex me likho"; return@Button }
                    // off + size overflow ho sakta tha (bada hex offset) — ghata kar check karo
                    if (off < 0 || off > data.size - patchBytes.size) { status = "Offset file se bahar hai"; return@Button }
                    val copy = data.copyOf(); patchBytes.copyInto(copy, off)
                    bytes = copy; hexText = hexDump(copy)
                    status = "Patch lag gaya — ab Save karo"
                },
                modifier = Modifier.weight(1f)
            ) { Text("Patch karo") }
            Button(
                onClick = {
                    val data = bytes
                    if (data == null) { status = "Pehle .so file chuno"; return@Button }
                    scope.launch {
                        val out = withContext(Dispatchers.IO) {
                            // Scoped storage: public Downloads fail ho to app
                            // ke apne Downloads folder me save karo.
                            val dirs = listOfNotNull(
                                File(
                                    android.os.Environment.getExternalStoragePublicDirectory(
                                        android.os.Environment.DIRECTORY_DOWNLOADS
                                    ), "DevBox"
                                ),
                                context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "DevBox") }
                            )
                            var lastError = "koi folder nahi mila"
                            var saved: String? = null
                            for (dir in dirs) {
                                try {
                                    dir.mkdirs()
                                    val f = File(dir, safeName(fileName, "edited.so"))
                                    if (!f.canonicalPath.startsWith(dir.canonicalPath)) return@withContext "Error: galat naam"
                                    f.writeBytes(data); saved = f.absolutePath; break
                                } catch (e: Exception) { lastError = e.message ?: "likh nahi paya" }
                            }
                            saved ?: "Error: $lastError"
                        }
                        status = if (out.startsWith("Error")) "✗ Save fail — $out" else "Save ho gaya: $out"
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Save karo") }
        }
    }
}
