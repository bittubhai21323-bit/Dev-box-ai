package com.example.devboxai.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.devboxai.DevAccessibilityService
import com.example.devboxai.R
import com.example.devboxai.controller.VoiceCommandManager
import com.example.devboxai.voice.WakeWordService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class VoiceRow(val cmd: String, val res: String, val lang: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceControlScreen() {
    val context = LocalContext.current
    val manager = remember { VoiceCommandManager(context) }
    val accessibilityOn by produceState(DevAccessibilityService.isRunning()) {
        while (true) { value = DevAccessibilityService.isRunning(); delay(1000) }
    }
    val history = remember { mutableStateListOf<VoiceRow>() }
    var typed by remember { mutableStateOf("") }
    var lastLang by remember { mutableStateOf("—") }
    var chatting by remember { mutableStateOf(false) }
    var voiceStatus by remember { mutableStateOf("") }

    fun startVoiceChat() {
        chatting = true
        voiceStatus = ""
        manager.listenAndChat(
            onHistory = { cmd, res, lang -> lastLang = lang; history.add(0, VoiceRow(cmd, res, lang)) },
            onEnd = { chatting = false }
        )
    }

    // Mic permission bina diye Speak button chup-chaap fail ho jata tha —
    // pehle permission mango, mile to hi chat shuru karo.
    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceChat()
        else voiceStatus = "Mic permission nahi mili — bina iske voice chat nahi chalega"
    }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(painter = painterResource(id = R.drawable.avatar), contentDescription = "DevBox",
                modifier = Modifier.size(130.dp).clip(CircleShape)
                    .border(3.dp, MaterialTheme.colorScheme.primary, CircleShape),
                contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.height(16.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(if (accessibilityOn) "✓ Accessibility ON — Boss ready" else "✗ Accessibility OFF",
                    color = if (accessibilityOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                if (!accessibilityOn) {
                    Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        Icon(Icons.Default.OpenInNew, null); Spacer(Modifier.width(4.dp)); Text("Enable Accessibility")
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // Chip pehle khaali tha (kuch nahi karta tha) — ab dabane par DevBox
        // bol ke sunayega ki aakhri language kaunsi pehchani gayi thi.
        AssistChip(
            onClick = {
                val lang = if (lastLang == "—") "en" else lastLang
                manager.speak(
                    if (lastLang == "—") "Boss, abhi koi language detect nahi hui" else "Boss, last detected language: $lastLang",
                    lang
                )
            },
            label = { Text("Last detected: $lastLang", fontFamily = FontFamily.Monospace) }
        )
        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) startVoiceChat()
                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            enabled = !chatting,
            modifier = Modifier.fillMaxWidth().height(80.dp)
        ) {
            Icon(Icons.Default.Mic, null, modifier = Modifier.size(32.dp)); Spacer(Modifier.width(12.dp))
            Text(if (chatting) "Baat chal rahi hai… 'Bas' bolo band karne ke liye" else "Speak — Voice Chat (any language)", style = MaterialTheme.typography.titleMedium)
        }
        if (voiceStatus.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(voiceStatus, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = typed, onValueChange = { typed = it }, label = { Text("Type to test") }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { if (typed.isNotBlank()) { manager.execute(typed) { cmd, res, lang -> lastLang = lang; history.add(0, VoiceRow(cmd, res, lang)) }; typed = "" } }) { Text("Run") }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { context.startForegroundService(Intent(context, WakeWordService::class.java)) }, modifier = Modifier.fillMaxWidth()) { Text("\"Hey DevBox\" hands-free ON") }
        Spacer(Modifier.height(16.dp))

        Text("History (${history.size})", style = MaterialTheme.typography.titleSmall)
        Card(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp).padding(8.dp)) {
                items(history) { row ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Chip dabane par wahi purana command dobara chalega
                            AssistChip(
                                onClick = {
                                    if (row.cmd.isNotBlank()) {
                                        manager.execute(row.cmd) { cmd, res, lang ->
                                            lastLang = lang; history.add(0, VoiceRow(cmd, res, lang))
                                        }
                                    }
                                },
                                label = { Text(row.lang, style = MaterialTheme.typography.labelSmall) }
                            )
                            Spacer(Modifier.width(6.dp)); Text("🎤 ${row.cmd}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                        Text("→ ${row.res}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { manager.shutdown() } }
}
