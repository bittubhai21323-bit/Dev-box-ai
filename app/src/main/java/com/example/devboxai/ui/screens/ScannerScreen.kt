package com.example.devboxai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.devboxai.DevBoxApp
import com.example.devboxai.security.ProcessGuardian
import com.example.devboxai.tools.HackerTools
import kotlinx.coroutines.launch

@Composable
fun ScannerScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as DevBoxApp
    val guardian = remember { ProcessGuardian(context, app.db.blockedAppDao(), app.db.securityLogDao()) }

    var tab by rememberSaveable { mutableStateOf(0) }
    val tabs = listOf("Risky Apps", "Web Scan", "Scan Tools", "Roz Tools")

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        when (tab) {
            0 -> RiskyAppsTab(guardian)
            1 -> WebScanTab()
            2 -> ScanToolsTab()
            3 -> DailyToolsScreen()
        }
    }
}

@Composable
private fun RiskyAppsTab(guardian: ProcessGuardian) {
    // State holder me hai — tab badalne par scan/result gayab nahi hoga
    val state = com.example.devboxai.security.AppScanState

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Button(onClick = { state.startScan(guardian) }, enabled = !state.scanning, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.scanning) "Scanning…" else "Scan all apps")
        }
        if (state.scanned && state.results.isEmpty() && !state.scanning) {
            Text("✓ Koi risky app nahi mila", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn {
            items(state.results, key = { it.packageName }) { r ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(r.label, style = MaterialTheme.typography.titleSmall)
                        Text(r.packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        r.risks.forEach { risk -> Text("⚠ $risk", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebScanTab() {
    val state = com.example.devboxai.security.WebScanState
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("🌐 Website Scan — URL dalo, website ki jaankari aur security grade milega", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.url, onValueChange = { state.url = it },
            label = { Text("Website URL (jaise https://example.com)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = { state.startScan() },
            enabled = !state.scanning && state.url.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (state.scanning) "Scanning…" else "Scan karo") }
        Spacer(Modifier.height(8.dp))
        Text(
            state.report, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        )
    }
}

@Composable
private fun ScanToolsTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var portHost by rememberSaveable { mutableStateOf("") }
    var portNum by rememberSaveable { mutableStateOf("80") }
    var portOut by rememberSaveable { mutableStateOf("") }
    var scamInput by rememberSaveable { mutableStateOf("") }
    var scamOut by rememberSaveable { mutableStateOf("") }
    var permOut by rememberSaveable { mutableStateOf("") }
    var wifiOut by rememberSaveable { mutableStateOf("") }
    var auditOut by rememberSaveable { mutableStateOf("") }
    var ipInput by rememberSaveable { mutableStateOf("") }
    var ipOut by rememberSaveable { mutableStateOf("") }
    var dnsInput by rememberSaveable { mutableStateOf("") }
    var dnsOut by rememberSaveable { mutableStateOf("") }
    // Asli password bundle me plain nahi — sirf remember
    var leakInput by remember { mutableStateOf("") }
    var leakOut by rememberSaveable { mutableStateOf("") }
    var numInput by rememberSaveable { mutableStateOf("") }
    var numOut by rememberSaveable { mutableStateOf("") }
    var emailInput by rememberSaveable { mutableStateOf("") }
    var emailOut by rememberSaveable { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current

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
        Text("🔍 Scanner", style = MaterialTheme.typography.titleMedium)
        Text(
            "Saare scan wale tools ek jagah — apne phone, apps aur network ki jaanch ke liye.",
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

        // Number Lookup
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📱 Number Lookup", style = MaterialTheme.typography.titleSmall)
                Text("Number kis state/circle ka hai — sirf number se state pata chalta hai, live location nahi.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = numInput, onValueChange = { numInput = it },
                    label = { Text("Mobile number") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                Button(onClick = { numOut = HackerTools.numberInfo(numInput) }) { Text("Lookup") }
                Out(numOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Gmail / Email Leak Check
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📧 Gmail Leak Check", style = MaterialTheme.typography.titleSmall)
                Text("Email kahan-kahan data leak me aaya hai, ye check karo. Apna email check karna sabse surakshit hai.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = emailInput, onValueChange = { emailInput = it },
                    label = { Text("Email (jaise naam@gmail.com)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                Button(onClick = {
                    scope.launch { emailOut = "Checking…"; emailOut = HackerTools.emailBreachCheck(emailInput) }
                }) { Text("Leak check karo") }
                Out(emailOut)
                Spacer(Modifier.height(6.dp))
                Text("Tumhare Google account se kaun si websites/apps judi hain, ye sirf Google tumhe dikhata hai — neeche wala button wahi page kholega (apne account se login karna padega).", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { uriHandler.openUri("https://myaccount.google.com/permissions") }) {
                    Text("Mere Google se judi websites dekho")
                }
                Spacer(Modifier.height(4.dp))
                Text("Tumhara account kaun-kaun se device me login hai aur kis sheher se — ye bhi Google ke official page par dikhta hai. Anjaan device dikhe to wahi se sign out kar sakte ho.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { uriHandler.openUri("https://myaccount.google.com/device-activity") }) {
                    Text("Mere Devices dekho (kahan login hai)")
                }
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
        Spacer(Modifier.height(10.dp))

        // Password Leak Check
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("💧 Password Leak Check", style = MaterialTheme.typography.titleSmall)
                Text("Password leak hua hai ya nahi — poora password bahar nahi jata, sirf uska chhota hissa jata hai.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = leakInput, onValueChange = { leakInput = it },
                    label = { Text("Password") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                Button(onClick = {
                    scope.launch { leakOut = "Checking…"; leakOut = HackerTools.passwordLeakCheck(leakInput) }
                }) { Text("Leak check") }
                Out(leakOut)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
