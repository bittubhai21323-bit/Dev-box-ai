package com.example.devboxai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.devboxai.termux.TermuxHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val TermGreen = Color(0xFF33FF66)
private val TermCyan = Color(0xFF00E5FF)
private val TermWhite = Color(0xFFE6E6E6)
private val TermGray = Color(0xFF8C8C8C)
private val TermBg = Color(0xFF050505)
private val TermBarBg = Color(0xFF1C1C1C)

private data class TermLine(val text: String, val isCommand: Boolean = false)

// Savers so terminal output + command history survive tab switches
private val termLineSaver = androidx.compose.runtime.saveable.listSaver<List<TermLine>, String>(
    save = { list -> list.map { (if (it.isCommand) "1" else "0") + it.text } },
    restore = { saved -> saved.map { TermLine(it.drop(1), it.startsWith("1")) } }
)
private val stringListSaver = androidx.compose.runtime.saveable.listSaver<List<String>, String>(
    save = { it },
    restore = { it }
)

/**
 * Kali-style in-app terminal — asli terminal jaisa look:
 * title bar, do-line Kali prompt, bina box ke seedha typing.
 * Local mode runs Android shell commands directly; Termux mode runs full
 * Linux commands through the Termux app when it is installed.
 */
@Composable
fun TerminalScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val termuxInstalled = remember { TermuxHelper.isTermuxInstalled(context) }

    var useTermux by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var workDirPath by rememberSaveable { mutableStateOf(context.filesDir.absolutePath) }
    val workDir = File(workDirPath)
    // Termux mode me har command naya shell hota hai, isliye cd ko yaad rakhna padta hai
    var termuxDir by rememberSaveable { mutableStateOf("") }
    var lines by rememberSaveable(stateSaver = termLineSaver) {
        mutableStateOf(
            listOf(
                TermLine("╔══════════════════════════════╗"),
                TermLine("║   DEVBOX  KALI  TERMINAL     ║"),
                TermLine("╚══════════════════════════════╝"),
                TermLine(""),
                TermLine("DevBox Kali Terminal v2.0"),
                TermLine("Type 'help' for commands. Mode: ${if (termuxInstalled) "Local shell (Termux available)" else "Local shell"}"),
                TermLine("")
            )
        )
    }
    var history by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(listOf<String>()) }
    var historyIndex by rememberSaveable { mutableStateOf(-1) }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val clipboard = LocalClipboardManager.current

    fun dirName(): String = if (useTermux) {
        if (termuxDir.isBlank()) "~" else File(termuxDir).name.ifBlank { "/" }
    } else workDir.name.ifBlank { "/" }

    fun hostName(): String = if (useTermux) "devbox@termux" else "devbox@kali"

    fun append(text: String, isCommand: Boolean = false) {
        lines = lines + TermLine(text, isCommand)
    }

    // true = command accept hua (caller input saaf kar sakta hai).
    // Pehle busy hone par bhi caller input saaf kar deta tha — type kiya
    // command gayab ho jata tha.
    fun runCommand(raw: String): Boolean {
        val cmd = raw.trim()
        if (cmd.isBlank() || busy) return false
        history = listOf(cmd) + history
        historyIndex = -1
        append("┌──(${hostName()})-[${dirName()}]", isCommand = true)
        append("└─$ $cmd", isCommand = true)

        when {
            cmd == "clear" -> { lines = emptyList(); return true }
            cmd == "help" -> {
                append(
                    """
                    Commands:
                      ls, pwd, cd <folder>, cat <file>, echo <text>
                      whoami, uname -a, df -h, free -m, ps, top -n1
                      ping -c3 8.8.8.8, ip addr, getprop <name>
                      clear — screen saaf karo
                      exit — (sirf screen par)
                    Neeche wali bar se Termux mode on karo to
                    python, git, nmap jaise poore Linux tools chalenge.
                    """.trimIndent()
                )
                return true
            }
            cmd == "exit" -> { append("logout (terminal band karne ke liye back dabao)"); return true }
            // "cdxyz" jaisa command cd na bane — sirf "cd" ya "cd <folder>"
            (cmd == "cd" || cmd.startsWith("cd ")) && !useTermux -> {
                val target = cmd.removePrefix("cd").trim()
                val newDir = when {
                    target.isBlank() || target == "~" -> context.filesDir
                    target == ".." -> workDir.parentFile ?: workDir
                    target.startsWith("/") -> File(target)
                    else -> File(workDir, target)
                }
                if (newDir.isDirectory) workDirPath = newDir.absolutePath
                else append("cd: no such directory: $target")
                return true
            }
            (cmd == "cd" || cmd.startsWith("cd ")) && useTermux -> {
                val target = cmd.removePrefix("cd").trim().ifBlank { "~" }
                busy = true
                scope.launch {
                    try {
                        val base = if (termuxDir.isBlank()) "cd ~" else "cd '${termuxDir.replace("'", "'\\''")}'"
                        val r = TermuxHelper.runAndWait(context, "$base && cd '${target.replace("'", "'\\''")}' && pwd", timeoutMs = 30_000)
                        val newPath = r?.stdout?.trim()?.lines()?.lastOrNull()
                        if (r != null && r.exit == 0 && !newPath.isNullOrBlank()) termuxDir = newPath
                        else append("cd: no such directory: $target")
                    } catch (e: Exception) {
                        append("cd error: ${e.message}")
                    } finally {
                        busy = false
                    }
                }
                return true
            }
        }

        busy = true
        scope.launch {
            try {
                val output = if (useTermux) {
                    val fullCmd = if (termuxDir.isBlank()) cmd
                        else "cd '${termuxDir.replace("'", "'\\''")}' && $cmd"
                    val result = TermuxHelper.runAndWait(context, fullCmd, timeoutMs = 60_000)
                    when {
                        result == null -> "Termux se jawab nahi aaya (Termux me allow-external-apps on karo)"
                        result.stdout.isNotBlank() -> result.stdout.trimEnd() +
                            if (result.stderr.isNotBlank()) "\n${result.stderr.trimEnd()}" else ""
                        result.stderr.isNotBlank() -> result.stderr.trimEnd()
                        else -> "(no output) [exit=${result.exit}]"
                    }
                } else {
                    runLocalShell(cmd, workDir)
                }
                append(output)
            } catch (e: Exception) {
                append("Error: ${e.message}")
            } finally {
                busy = false
            }
        }
        return true
    }

    LaunchedEffect(lines.size, busy) {
        // +2 = active prompt ki do line
        listState.animateScrollToItem(lines.size + 1)
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(Modifier.fillMaxSize().background(TermBg)) {
        // Title bar — asli terminal window jaisi
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(TermBarBg).padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Box(Modifier.size(12.dp).background(Color(0xFFFF5F56), CircleShape))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(12.dp).background(Color(0xFFFFBD2E), CircleShape))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(12.dp).background(Color(0xFF27C93F), CircleShape))
            Spacer(Modifier.width(14.dp))
            Text(
                "${hostName()}: ${dirName()}",
                color = TermGray, fontFamily = FontFamily.Monospace, fontSize = 13.sp
            )
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = TermGreen, strokeWidth = 2.dp)
        }

        // Output + active prompt (tap karne par typing shuru)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .clickable { focusRequester.requestFocus() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            items(lines) { line ->
                val color = when {
                    line.text.startsWith("┌──") -> TermCyan
                    line.text.startsWith("╔") || line.text.startsWith("║") || line.text.startsWith("╚") -> TermCyan
                    line.isCommand -> TermWhite
                    else -> TermGreen
                }
                SelectionContainer {
                    Text(
                        line.text,
                        color = color,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
            }
            // Active prompt — Kali style do line
            item {
                Text(
                    "┌──(${hostName()})-[${dirName()}]",
                    color = TermCyan, fontFamily = FontFamily.Monospace, fontSize = 12.sp
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("└─$ ", color = TermWhite, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f).focusRequester(focusRequester),
                        singleLine = true,
                        textStyle = TextStyle(
                            color = TermGreen, fontFamily = FontFamily.Monospace, fontSize = 13.sp
                        ),
                        cursorBrush = SolidColor(TermGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (runCommand(input)) input = ""
                        })
                    )
                }
            }
        }

        // Bottom bar — terminal style, bina app wale button ke
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().background(TermBarBg).padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                "[Local]",
                color = if (!useTermux) TermGreen else TermGray,
                fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.clickable {
                    if (useTermux) { useTermux = false; append("── Local shell mode ──") }
                }.padding(6.dp)
            )
            Text(
                "[Termux]",
                color = if (useTermux) TermCyan else TermGray,
                fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.clickable {
                    if (!useTermux) {
                        if (!termuxInstalled) append("Termux installed nahi hai — F-Droid se lagao, phir ye mode chalega.")
                        else { useTermux = true; append("── Termux mode ON ──") }
                    }
                }.padding(6.dp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                "⧉ Copy",
                color = TermGreen, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(lines.joinToString("\n") { it.text }))
                    android.widget.Toast.makeText(context, "Terminal output copy ho gaya", android.widget.Toast.LENGTH_SHORT).show()
                }.padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Text(
                "▲",
                color = TermCyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable {
                    if (historyIndex < history.size - 1) {
                        historyIndex++
                        input = history[historyIndex]
                    }
                }.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Text(
                "▼",
                color = TermCyan, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable {
                    if (historyIndex > 0) {
                        historyIndex--
                        input = history[historyIndex]
                    } else {
                        historyIndex = -1
                        input = ""
                    }
                }.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            Text(
                "⏎",
                color = TermGreen, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                modifier = Modifier.clickable { if (runCommand(input)) input = "" }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

private suspend fun runLocalShell(command: String, workDir: File): String = withContext(Dispatchers.IO) {
    try {
        val process = ProcessBuilder("sh", "-c", command)
            .directory(workDir)
            .redirectErrorStream(true)
            .start()
        val sb = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(sb) { if (sb.length < 50_000) sb.append(line).append("\n") }
                }
            } catch (_: Exception) {}
        }
        reader.start()
        val finished = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            reader.join(1000)
            val partial = synchronized(sb) { sb.toString() }.trimEnd()
            return@withContext (if (partial.isBlank()) "" else partial + "\n") +
                "⏱ Command 30 second me pura nahi hua — rok diya gaya. (ping ke liye 'ping -c3' use karo)"
        }
        reader.join(2000)
        val trimmed = synchronized(sb) { sb.toString() }.trimEnd()
        if (trimmed.isBlank()) "(no output)" else trimmed
    } catch (e: Exception) {
        "Error: ${e.message}"
    }
}
