package com.example.devboxai.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.devboxai.tools.DailyTools
import kotlinx.coroutines.launch

@Composable
fun DailyToolsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var qrInput by rememberSaveable { mutableStateOf("") }
    var qrBmp by remember { mutableStateOf<Bitmap?>(null) }
    var qrOut by rememberSaveable { mutableStateOf("") }
    var textInput by rememberSaveable { mutableStateOf("") }
    var textOut by rememberSaveable { mutableStateOf("") }
    var convInput by rememberSaveable { mutableStateOf("") }
    var convBase by rememberSaveable { mutableStateOf(10) }
    var convOut by rememberSaveable { mutableStateOf("") }
    var subnetInput by rememberSaveable { mutableStateOf("") }
    var subnetOut by rememberSaveable { mutableStateOf("") }
    var jwtInput by rememberSaveable { mutableStateOf("") }
    var jwtOut by rememberSaveable { mutableStateOf("") }
    var urlInput by rememberSaveable { mutableStateOf("") }
    var urlOut by rememberSaveable { mutableStateOf("") }
    var pingInput by rememberSaveable { mutableStateOf("") }
    var pingOut by rememberSaveable { mutableStateOf("") }
    var speedOut by rememberSaveable { mutableStateOf("") }
    var fileOut by rememberSaveable { mutableStateOf("") }
    var macInput by rememberSaveable { mutableStateOf("") }
    var macOut by rememberSaveable { mutableStateOf("") }
    var devOut by rememberSaveable { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { fileOut = "Hash nikal raha hai…"; fileOut = DailyTools.fileHash(context, uri) }
        }
    }

    @Composable
    fun Out(text: String) {
        if (text.isNotBlank()) Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 8.dp)
        )
    }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("🧰 Roz Ke Tools", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))

        // QR Generator
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📷 QR Code Generator", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = qrInput, onValueChange = { qrInput = it },
                    label = { Text("Link ya text") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch {
                        qrOut = "QR ban raha hai…"
                        qrBmp = DailyTools.qrBitmap(qrInput)
                        qrOut = if (qrBmp == null) "QR nahi bana — internet check karo" else ""
                    }
                }) { Text("QR banao") }
                qrBmp?.let {
                    Image(bitmap = it.asImageBitmap(), contentDescription = "QR Code", modifier = Modifier.size(220.dp).padding(top = 8.dp))
                }
                Out(qrOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Text Tools
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("✏ Text Tools", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = textInput, onValueChange = { textInput = it },
                    label = { Text("Text likho/paste karo") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { textOut = DailyTools.textStats(textInput) }) { Text("Count") }
                    OutlinedButton(onClick = { textOut = DailyTools.textTransform(textInput, "upper") }) { Text("BADA") }
                    OutlinedButton(onClick = { textOut = DailyTools.textTransform(textInput, "lower") }) { Text("chhota") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { textOut = DailyTools.textTransform(textInput, "title") }) { Text("Title Case") }
                    OutlinedButton(onClick = { textOut = DailyTools.textTransform(textInput, "reverse") }) { Text("Ulta") }
                    OutlinedButton(onClick = { textOut = DailyTools.textTransform(textInput, "spaces") }) { Text("Space saaf") }
                }
                Out(textOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Number Converter
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🔢 Number Converter (Binary/Hex/Decimal)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = convInput, onValueChange = { convInput = it },
                    label = { Text("Number") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = convBase == 2, onClick = { convBase = 2 }, label = { Text("Binary") })
                    FilterChip(selected = convBase == 10, onClick = { convBase = 10 }, label = { Text("Decimal") })
                    FilterChip(selected = convBase == 16, onClick = { convBase = 16 }, label = { Text("Hex") })
                }
                Button(onClick = { convOut = DailyTools.convertNumber(convInput, convBase) }) { Text("Convert") }
                Out(convOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Subnet Calculator
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🕸 Subnet Calculator", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = subnetInput, onValueChange = { subnetInput = it },
                    label = { Text("IP/CIDR (jaise 192.168.1.5/24)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = { subnetOut = DailyTools.subnetCalc(subnetInput) }) { Text("Calculate") }
                Out(subnetOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // JWT Decoder
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🎫 JWT Token Decoder", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = jwtInput, onValueChange = { jwtInput = it },
                    label = { Text("JWT token paste karo") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
                Button(onClick = { jwtOut = DailyTools.jwtDecode(jwtInput) }) { Text("Decode") }
                Out(jwtOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // URL Encode/Decode
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🔗 URL Encode / Decode", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = urlInput, onValueChange = { urlInput = it },
                    label = { Text("Text ya URL") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { urlOut = DailyTools.urlEncode(urlInput) }) { Text("Encode") }
                    OutlinedButton(onClick = { urlOut = DailyTools.urlDecode(urlInput) }) { Text("Decode") }
                }
                Out(urlOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Ping
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🏓 Ping Test", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = pingInput, onValueChange = { pingInput = it },
                    label = { Text("Host (jaise google.com)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch { pingOut = "Ping ho raha hai…"; pingOut = DailyTools.ping(pingInput) }
                }) { Text("Ping") }
                Out(pingOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Speed Test
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🚀 Internet Speed Test", style = MaterialTheme.typography.titleSmall)
                Button(onClick = {
                    scope.launch { speedOut = "Test ho raha hai… (5 MB download hoga)"; speedOut = DailyTools.speedTest() }
                }) { Text("Speed check") }
                Out(speedOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // File Hash
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🗂 File Hash (APK Verify)", style = MaterialTheme.typography.titleSmall)
                Text("Kisi bhi file/APK ka MD5 + SHA-256 nikalo — file asli hai ya badli hui, pata chalega.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { filePicker.launch(arrayOf("*/*")) }) { Text("File chuno") }
                Out(fileOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // MAC Lookup
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🏭 MAC Address Lookup", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = macInput, onValueChange = { macInput = it },
                    label = { Text("MAC (jaise AA:BB:CC:DD:EE:FF)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch { macOut = "Checking…"; macOut = DailyTools.macLookup(macInput) }
                }) { Text("Company dekho") }
                Out(macOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Device Info
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📱 Device Info", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { devOut = DailyTools.deviceInfo(context) }) { Text("Info dekho") }
                Out(devOut)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
