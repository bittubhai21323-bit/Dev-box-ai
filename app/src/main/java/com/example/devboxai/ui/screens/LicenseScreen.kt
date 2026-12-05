package com.example.devboxai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.devboxai.license.LicenseManager
import kotlinx.coroutines.launch

/**
 * License screen — bina sahi key ke DevBox nahi khulega (Boss, 2026-12-05).
 * Boss apne Firebase Admin login se hamesha andar ja sakta hai.
 */
@Composable
fun LicenseScreen(onLicensed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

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
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                busy = true; error = ""
                scope.launch {
                    when (val r = LicenseManager.activate(context, key)) {
                        is LicenseManager.Result.Licensed -> onLicensed()
                        is LicenseManager.Result.Denied -> error = r.reason
                    }
                    busy = false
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
        Spacer(Modifier.height(24.dp))
        Text(
            "Key kharidne ke liye DevBox AI ki website se order karo. " +
            "Key ek hi phone par chalegi.",
            fontSize = 13.sp
        )
        Spacer(Modifier.height(32.dp))
        // Boss ka apna rasta: Firebase Admin login se bina key ke andar.
        // (Public sign-up band hai, isliye login sirf Boss hi kar sakta hai.)
        var showBossLogin by remember { mutableStateOf(false) }
        var bossEmail by remember { mutableStateOf("") }
        var bossPass by remember { mutableStateOf("") }
        TextButton(onClick = { showBossLogin = !showBossLogin }) {
            Text("Boss Login")
        }
        if (showBossLogin) {
            OutlinedTextField(
                value = bossEmail, onValueChange = { bossEmail = it },
                label = { Text("Boss Email") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bossPass, onValueChange = { bossPass = it },
                label = { Text("Password") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        val r = com.example.devboxai.firebase.AdminAuth.signIn(bossEmail.trim(), bossPass)
                        if (r.isSuccess) onLicensed() else error = "Login nahi hua — email/password check karo"
                        busy = false
                    }
                },
                enabled = !busy && bossEmail.isNotBlank() && bossPass.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Boss Login karo") }
        }
    }
}
