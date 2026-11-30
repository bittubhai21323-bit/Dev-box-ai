package com.example.devboxai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.devboxai.tools.HackerTools
import kotlinx.coroutines.launch

@Composable
fun HackerToolsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var ipInput by rememberSaveable { mutableStateOf("") }
    var ipOut by rememberSaveable { mutableStateOf("") }
    var numInput by rememberSaveable { mutableStateOf("") }
    var numOut by rememberSaveable { mutableStateOf("") }
    var pwInput by rememberSaveable { mutableStateOf("") }
    var pwOut by rememberSaveable { mutableStateOf("") }
    var pwLen by rememberSaveable { mutableStateOf(12f) }
    var pwSym by rememberSaveable { mutableStateOf(true) }
    var hashInput by rememberSaveable { mutableStateOf("") }
    var hashOut by rememberSaveable { mutableStateOf("") }
    var b64Input by rememberSaveable { mutableStateOf("") }
    var b64Out by rememberSaveable { mutableStateOf("") }
    var dnsInput by rememberSaveable { mutableStateOf("") }
    var dnsOut by rememberSaveable { mutableStateOf("") }
    var portHost by rememberSaveable { mutableStateOf("") }
    var portNum by rememberSaveable { mutableStateOf("80") }
    var portOut by rememberSaveable { mutableStateOf("") }
    var wifiOut by rememberSaveable { mutableStateOf("") }
    var auditOut by rememberSaveable { mutableStateOf("") }
    var scamInput by rememberSaveable { mutableStateOf("") }
    var scamOut by rememberSaveable { mutableStateOf("") }
    var leakInput by rememberSaveable { mutableStateOf("") }
    var leakOut by rememberSaveable { mutableStateOf("") }
    var permOut by rememberSaveable { mutableStateOf("") }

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
        Text("🕶 Hacker Toolkit", style = MaterialTheme.typography.titleMedium)
        Text(
            "Seekhne aur apne phone/network ki jaanch ke liye. Dusro ke account hack karne ka tool isme nahi hai.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))

        // IP Lookup
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🌐 IP Lookup", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = ipInput, onValueChange = { ipInput = it },
                    label = { Text("IP address (khaali = apna IP)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            ipOut = "Checking…"
                            val ip = if (ipInput.isBlank()) HackerTools.myPublicIp() else ipInput
                            ipOut = if (ip.startsWith("Error")) ip else HackerTools.ipLookup(ip)
                        }
                    }) { Text("Lookup") }
                    OutlinedButton(onClick = {
                        scope.launch { ipOut = "Apna IP: " + HackerTools.myPublicIp() }
                    }) { Text("Mera IP") }
                }
                Out(ipOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Number Info
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📱 Number Info", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = numInput, onValueChange = { numInput = it },
                    label = { Text("Mobile number") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                Button(onClick = { numOut = HackerTools.numberInfo(numInput) }) { Text("Check") }
                Out(numOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Password
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🔐 Password Checker + Generator", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = pwInput, onValueChange = { pwInput = it },
                    label = { Text("Password check karo") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { pwOut = HackerTools.passwordStrength(pwInput) }) { Text("Strength") }
                    OutlinedButton(onClick = {
                        pwOut = "Naya password: " + HackerTools.generatePassword(pwLen.toInt(), pwSym)
                    }) { Text("Generate") }
                }
                Text("Length: ${pwLen.toInt()}", style = MaterialTheme.typography.bodySmall)
                Slider(value = pwLen, onValueChange = { pwLen = it }, valueRange = 6f..32f, steps = 25)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = pwSym, onCheckedChange = { pwSym = it })
                    Text("Symbols (!@#) jodo", style = MaterialTheme.typography.bodySmall)
                }
                Out(pwOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Hash
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🔑 Hash Generator (MD5 / SHA-1 / SHA-256)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = hashInput, onValueChange = { hashInput = it },
                    label = { Text("Text") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = { hashOut = HackerTools.hash(hashInput) }) { Text("Hash banao") }
                Out(hashOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Base64
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🧬 Base64 Encode / Decode", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = b64Input, onValueChange = { b64Input = it },
                    label = { Text("Text ya Base64") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { b64Out = HackerTools.base64Encode(b64Input) }) { Text("Encode") }
                    OutlinedButton(onClick = { b64Out = HackerTools.base64Decode(b64Input) }) { Text("Decode") }
                }
                Out(b64Out)
            }
        }
        Spacer(Modifier.height(10.dp))

        // DNS
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🛰 DNS Lookup", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = dnsInput, onValueChange = { dnsInput = it },
                    label = { Text("Website (jaise google.com)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch { dnsOut = "Checking…"; dnsOut = HackerTools.dnsLookup(dnsInput) }
                }) { Text("Lookup") }
                Out(dnsOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Port Check
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🔌 Port Checker", style = MaterialTheme.typography.titleSmall)
                Text("Sirf apne network/devices par use karo.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = portHost, onValueChange = { portHost = it },
                    label = { Text("Host / IP") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                OutlinedTextField(
                    value = portNum, onValueChange = { portNum = it.filter { c -> c.isDigit() } },
                    label = { Text("Port (jaise 80, 443, 22)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Button(onClick = {
                    scope.launch {
                        portOut = "Checking…"
                        portOut = HackerTools.portCheck(portHost, portNum.toIntOrNull() ?: 80)
                    }
                }) { Text("Check") }
                Out(portOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Scam Checker
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🚨 Scam SMS / Link Checker", style = MaterialTheme.typography.titleSmall)
                Text("Shak wala SMS ya message yahan paste karo, DevBox batayega fraud hai ya nahi.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = scamInput, onValueChange = { scamInput = it },
                    label = { Text("SMS / message paste karo") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3
                )
                Button(onClick = { scamOut = HackerTools.scamCheck(scamInput) }) { Text("Check karo") }
                Out(scamOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Password Leak Check
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("💧 Password Leak Check", style = MaterialTheme.typography.titleSmall)
                Text("Password leak hua hai ya nahi — poora password bahar nahi jata, sirf uska chhota hissa jata hai.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = leakInput, onValueChange = { leakInput = it },
                    label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch { leakOut = "Checking…"; leakOut = HackerTools.passwordLeakCheck(leakInput) }
                }) { Text("Leak check") }
                Out(leakOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // App Permission Audit
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📋 App Permission Audit", style = MaterialTheme.typography.titleSmall)
                Text("Kaun si apps tumhara SMS, mic, camera, location dekh sakti hain.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    scope.launch { permOut = "Checking…"; permOut = HackerTools.appPermissionAudit(context) }
                }) { Text("Audit karo") }
                Out(permOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // WiFi
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📶 WiFi Scanner", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { wifiOut = HackerTools.wifiInfo(context) }) { Text("Scan") }
                Out(wifiOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Security Audit
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🛡 Phone Security Audit", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { auditOut = HackerTools.securityAudit(context) }) { Text("Audit karo") }
                Out(auditOut)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
