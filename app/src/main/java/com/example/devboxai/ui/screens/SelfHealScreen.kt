package com.example.devboxai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.devboxai.SettingsStore
import com.example.devboxai.backup.BackupManager
import com.example.devboxai.crash.BugReporter
import com.example.devboxai.selfheal.HealthChecker
import com.example.devboxai.update.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SelfHealScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bm = remember { BackupManager(context) }
    val hc = remember { HealthChecker(context) }
    val um = remember { UpdateManager(context) }
    val br = remember { BugReporter(context) }
    val store = remember { SettingsStore(context) }

    var status by rememberSaveable { mutableStateOf("") }
    var backups by remember { mutableStateOf<List<File>>(emptyList()) }
    var crashes by remember { mutableStateOf<List<File>>(emptyList()) }
    // Auto-backup wala hi password yahan dikhega — ek hi password har jagah.
    // (Purane manual backup "boss12345" se bane hain to restore ke time wo type karna hoga.)
    // Password saveable bundle me plain nahi rakhna — sirf remember (rotation
    // par dobara type karna padega, lekin leak nahi hoga).
    var pw by remember { mutableStateOf(store.backupPassword) }
    var health by remember { mutableStateOf<HealthChecker.Report?>(null) }
    var dlProgress by rememberSaveable { mutableStateOf(0) }
    var showResetConfirm by remember { mutableStateOf(false) }

    // listBackups/localCrashes disk IO hai — main thread par mat karo
    fun refresh() {
        scope.launch {
            val b = withContext(Dispatchers.IO) { bm.listBackups() }
            val c = withContext(Dispatchers.IO) { br.localCrashes() }
            backups = b; crashes = c
        }
    }
    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("Self-Heal Dashboard", style = MaterialTheme.typography.titleMedium)
        Text("Version ${um.currentVersionName()}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Health check", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { scope.launch { status = "Checking…"; try { val r = hc.check(); health = r; status = if (r.healthy) "✓ OK" else "⚠ Issues" } catch (e: Exception) { status = "✗ Check fail: ${e.message}" } } }) { Text("Run check") }
                health?.let { r ->
                    Text(if (r.healthy) "✓ OK" else "Issues: " + r.issues.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Backup", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(value = pw, onValueChange = { pw = it }, label = { Text("Backup password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { status = "Creating…"; try { if (pw.isNotBlank()) store.backupPassword = pw; status = bm.createBackup(pw).message } catch (e: Exception) { status = "✗ Backup fail: ${e.message}" }; refresh() } }) { Text("Create") }
                    OutlinedButton(onClick = { refresh() }) { Text("Refresh") }
                }
                backups.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { status = "Restoring…"; status = try { bm.restoreBackup(f, pw).message } catch (e: Exception) { "✗ Restore fail: ${e.message}" } } }) { Text("Restore") }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Crash reports: ${crashes.size}", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { status = "Uploading…"; status = try { "Uploaded ${br.uploadPending()}" } catch (e: Exception) { "✗ Upload fail: ${e.message}" }; refresh() } }) { Text("Upload") }
                    OutlinedButton(onClick = { br.clearLocal(); refresh(); status = "Cleared" }) { Text("Clear") }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Update", style = MaterialTheme.typography.titleSmall)
                Text("GitHub release se naya build check hota hai", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { dlProgress / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                // Pehle ye button nakli tha: hamesha example.com se download
                // try karta tha aur "Downloading…" par atka rehta tha. Ab asli
                // GitHub check (Settings/HUD wala hi rasta).
                Button(onClick = { scope.launch {
                    status = "Update check ho raha hai…"
                    val info = um.checkFromGitHub()
                    if (info.available) {
                        if (!um.canInstallPackages()) {
                            um.requestInstallPermission()
                            status = "Pehle 'Install unknown apps' ki permission do, phir dobara dabao"
                        } else {
                            status = "Downloading…"
                            dlProgress = 0
                            val apk = um.downloadApk(info.apkUrl) { dlProgress = it }
                            if (apk != null) {
                                status = "Installing…"
                                val launched = um.installApkFallback(apk)
                                if (launched) um.markInstalled(info.changelog.removePrefix("Stamp: "))
                                else status = "Install fail — dobara try karo"
                            } else status = "Download fail — internet check karo"
                        }
                    } else status = "✓ App up-to-date hai"
                } }) { Text("Check update") }
            }
        }
        Spacer(Modifier.height(10.dp))

        // Ek tap me poora DB ud jata tha — pehle confirm mango
        Button(onClick = { showResetConfirm = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Reset database") }
        if (showResetConfirm) {
            AlertDialog(
                onDismissRequest = { showResetConfirm = false },
                title = { Text("Database reset karein?") },
                text = { Text("Saara local data (chat, tasks, journal, reminders) mit jayega. Ye wapas nahi aayega.") },
                confirmButton = {
                    TextButton(onClick = {
                        showResetConfirm = false
                        scope.launch { status = try { hc.resetDatabase(); "DB wiped" } catch (e: Exception) { "✗ Reset fail: ${e.message}" } }
                    }) { Text("Ha, reset karo") }
                },
                dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } }
            )
        }

        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 12.dp))
    }
}
