package com.example.devboxai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.devboxai.license.LicenseManager
import kotlinx.coroutines.launch

/**
 * License screen — bina sahi key ke DevBox nahi khulega (Boss, 2026-12-05).
 * Boss apne Firebase Admin login se hamesha andar ja sakta hai.
 */
@Composable
fun LicenseScreen(onLicensed: () -> Unit, onOpenFirebaseSetup: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Rotation par typed key/error gayab na ho — saveable rakho (busy nahi,
    // warna rotation ke baad button hamesha disabled reh jayega).
    var key by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("DevBox AI", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("License Key dalo", fontSize = 18.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = key,
            onValueChange = { key = it; error = "" },
            label = { Text("DEVBOX-XXXX-XXXX-XXXX") },
            // Security (2026-12-05): key screen par khuli na dikhe (screenshot/peek).
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                busy = true; error = ""
                scope.launch {
                    try {
                        when (val r = LicenseManager.activate(context, key)) {
                            is LicenseManager.Result.Licensed -> onLicensed()
                            is LicenseManager.Result.Denied -> error = r.reason
                        }
                    } catch (e: Exception) {
                        error = "Check fail ho gaya — dobara try karo"
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && key.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Check ho raha hai..." else "Activate karo")
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        // Fresh install par Firebase creds save nahi hote, isliye server se
        // key check hi nahi ho pata tha aur Activate hamesha fail hota tha.
        // Boss yahin se Firebase setup khol sakta hai.
        val firebaseConfigured = remember {
            try { com.example.devboxai.firebase.FirebaseConfigStore(context).isConfigured() }
            catch (_: Exception) { false }
        }
        if (!firebaseConfigured) {
            Spacer(Modifier.height(20.dp))
            Text(
                "Server setup nahi hai — pehle Firebase connect karo, phir key check hogi.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenFirebaseSetup, modifier = Modifier.fillMaxWidth()) {
                Text("Firebase setup kholo")
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Key kharidne ke liye DevBox AI ki website se order karo. " +
            "Key ek hi phone par chalegi.",
            fontSize = 13.sp
        )
    }
}
