package com.example.devboxai.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.devboxai.DevBoxApp
import com.example.devboxai.R
import com.example.devboxai.SettingsStore
import com.example.devboxai.ai.ConversationEngine
import com.example.devboxai.voice.TtsHelper
import com.example.devboxai.voice.VoiceInputHelper
import kotlinx.coroutines.launch

@Composable
fun ChatScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as DevBoxApp
    val store = remember { SettingsStore(context) }
    val engine = remember { ConversationEngine(app.db.chatDao(), { store.openAiKey }, { context }) }
    val scope = rememberCoroutineScope()
    val tts = remember { TtsHelper(context) }

    // Boss rule (2026-12-04): chat history save rahe — app band karke dobara
    // kholne par bhi wahi purani chat khulti hai (conversationId prefs me save).
    var conversationId by rememberSaveable {
        mutableStateOf(
            store.chatConversationId.ifBlank {
                engine.newConversationId().also { store.chatConversationId = it }
            }
        )
    }
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val messages by app.db.chatDao().messages(conversationId).collectAsState(initial = emptyList())
    val listState = rememberLazyListState()

    // Naya message aane par neeche scroll karo — pehle jawab screen ke
    // neeche chhupa rehta tha, Boss ko khud scroll karna padta tha.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            try { listState.animateScrollToItem(messages.lastIndex) } catch (_: Exception) {}
        }
    }

    // Ek hi recognizer rakho — har tap par naya helper banane se purana
    // recognizer leak hota tha aur mic ke liye ladta tha.
    var voiceHelper by remember { mutableStateOf<VoiceInputHelper?>(null) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            voiceHelper?.destroy()
            voiceHelper = VoiceInputHelper(context, onResult = { input = it }).also { it.start() }
        }
    }

    // Voice wale saare features chat section ke andar hi hain (Boss ki baat)
    var tab by rememberSaveable { mutableStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Chat") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Voice") })
        }
        if (tab == 1) {
            VoiceControlScreen()
            return@Column
        }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        LazyColumn(Modifier.weight(1f), state = listState) {
            items(messages) { m ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                        if (m.role != "user") {
                            Image(
                                painter = painterResource(id = R.drawable.avatar),
                                contentDescription = null,
                                modifier = Modifier.size(36.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column {
                            Text(if (m.role == "user") "You (Boss)" else "DevBox",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            SelectionContainer {
                                Text(m.content, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { micPerm.launch(Manifest.permission.RECORD_AUDIO) }) {
                Icon(Icons.Default.Mic, "Voice")
            }
            OutlinedTextField(value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f), placeholder = { Text("Ask DevBox...") })
            IconButton(enabled = !busy && input.isNotBlank(), onClick = {
                val q = input; input = ""; busy = true
                scope.launch {
                    try {
                        engine.send(conversationId, q)
                        // Boss's rule (2026-12-04): DevBox chat ke message khud na padhe.
                        // Reply sirf screen par dikhega; sunna ho to Volume button dabao.
                    } catch (_: Exception) {
                        // send() ke andar error reply save ho jata hai; yahan sirf
                        // busy reset pakka karo taaki Send button atke nahi.
                    } finally {
                        busy = false
                    }
                }
            }) { Icon(Icons.Default.Send, "Send") }
            IconButton(onClick = {
                val last = messages.lastOrNull()
                if (last != null) tts.speak(last.content)
                else android.widget.Toast.makeText(context, "Pehle ek message bhejo", android.widget.Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Default.VolumeUp, "Speak")
            }
        }
    }
    }
    DisposableEffect(Unit) { onDispose { tts.shutdown(); voiceHelper?.destroy() } }
}
