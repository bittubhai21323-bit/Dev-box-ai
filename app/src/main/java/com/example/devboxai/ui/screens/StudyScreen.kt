package com.example.devboxai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.devboxai.DevBoxApp
import com.example.devboxai.NotificationHelper
import com.example.devboxai.SettingsStore
import com.example.devboxai.ai.ConversationEngine
import com.example.devboxai.tools.StudyTools
import com.example.devboxai.voice.TtsHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StudyScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as DevBoxApp
    val store = remember { SettingsStore(context) }
    val engine = remember { ConversationEngine(app.db.chatDao(), { store.openAiKey }, { context }) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var aiType by rememberSaveable { mutableStateOf("assignment") }
    var aiInput by rememberSaveable { mutableStateOf("") }
    var aiOut by rememberSaveable { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }

    var pdfTitle by rememberSaveable { mutableStateOf("") }
    var pdfText by rememberSaveable { mutableStateOf("") }
    var pdfOut by rememberSaveable { mutableStateOf("") }

    var imgPdfOut by rememberSaveable { mutableStateOf("") }
    var compQuality by rememberSaveable { mutableStateOf(70f) }
    var compOut by rememberSaveable { mutableStateOf("") }

    var emiP by rememberSaveable { mutableStateOf("") }
    var emiR by rememberSaveable { mutableStateOf("") }
    var emiM by rememberSaveable { mutableStateOf("") }
    var calcOut by rememberSaveable { mutableStateOf("") }
    var gstAmt by rememberSaveable { mutableStateOf("") }
    var gstRate by rememberSaveable { mutableStateOf("18") }
    var pctPart by rememberSaveable { mutableStateOf("") }
    var pctTotal by rememberSaveable { mutableStateOf("") }
    var dob by rememberSaveable { mutableStateOf("") }
    var dateFrom by rememberSaveable { mutableStateOf("") }
    var dateTo by rememberSaveable { mutableStateOf("") }

    var unitVal by rememberSaveable { mutableStateOf("") }
    var unitFrom by rememberSaveable { mutableStateOf("km") }
    var unitTo by rememberSaveable { mutableStateOf("m") }
    var unitOut by rememberSaveable { mutableStateOf("") }

    var timerLeft by rememberSaveable { mutableStateOf(25 * 60) }
    // Rotation par timer ruk na jaye — running state bhi saveable rakho
    var timerRunning by rememberSaveable { mutableStateOf(false) }
    // Har baar naya TtsHelper banane se TTS engine leak hota tha — ek hi rakho
    val timerTts = remember { TtsHelper(context) }
    DisposableEffect(Unit) { onDispose { timerTts.shutdown() } }
    LaunchedEffect(timerRunning) {
        while (timerRunning && timerLeft > 0) {
            delay(1000)
            timerLeft--
        }
        if (timerRunning && timerLeft == 0) {
            timerRunning = false
            try { timerTts.speak("Boss, time ho gaya. Thoda break lo.") } catch (_: Exception) {}
            try { NotificationHelper.show(context, "⏰ Padhai Timer", "25 minute ho gaye Boss, break lo!") } catch (_: Exception) {}
        }
    }

    val imgPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                imgPdfOut = "PDF ban raha hai…"
                val f = StudyTools.imagesToPdf(context, uris)
                imgPdfOut = if (f != null) "✓ PDF ban gaya: ${f.name}" else "PDF nahi bana"
                if (f != null) StudyTools.shareFile(context, f, "application/pdf")
            }
        }
    }
    val compPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { compOut = "Compress ho raha hai…"; compOut = StudyTools.compressImage(context, uri, compQuality.toInt()) }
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
        Text("📚 Padhai / Office", style = MaterialTheme.typography.titleMedium)
        Text("College assignment, office ka kaam, PDF, calculator — sab yahan.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))

        // AI Helper
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🤖 AI Assignment / Office Helper", style = MaterialTheme.typography.titleSmall)
                val types = listOf(
                    "assignment" to "Assignment", "essay" to "Essay", "letter" to "Letter",
                    "email" to "Email", "resume" to "Resume", "summary" to "Summary",
                    "translate_en" to "Hindi→English", "translate_hi" to "English→Hindi",
                    "grammar" to "Grammar Fix", "paraphrase" to "Apne Shabdon Me"
                )
                types.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (key, label) ->
                            FilterChip(selected = aiType == key, onClick = { aiType = key }, label = { Text(label) })
                        }
                    }
                }
                OutlinedTextField(
                    value = aiInput, onValueChange = { aiInput = it },
                    label = { Text("Topic ya text likho") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                aiBusy = true; aiOut = "AI likh raha hai…"
                                try {
                                    aiOut = try { engine.askAiRaw(StudyTools.aiPrompt(aiType, aiInput)) }
                                            catch (e: Exception) { "Error: ${e.message}" }
                                } finally {
                                    aiBusy = false
                                }
                            }
                        },
                        enabled = !aiBusy
                    ) { Text("Generate") }
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(aiOut)) }) { Text("Copy") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val f = StudyTools.textToPdf(context, "DevBox Document", aiOut)
                            if (f != null) StudyTools.shareFile(context, f, "application/pdf")
                        }
                    }) { Text("PDF") }
                }
                Out(aiOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Text -> PDF
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📄 Text se PDF", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = pdfTitle, onValueChange = { pdfTitle = it },
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                OutlinedTextField(
                    value = pdfText, onValueChange = { pdfText = it },
                    label = { Text("Text") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3
                )
                Button(onClick = {
                    scope.launch {
                        val f = StudyTools.textToPdf(context, pdfTitle, pdfText)
                        pdfOut = if (f != null) "✓ PDF ban gaya: ${f.name}" else "PDF nahi bana"
                        if (f != null) StudyTools.shareFile(context, f, "application/pdf")
                    }
                }) { Text("PDF banao + Share") }
                Out(pdfOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Image -> PDF + Compressor
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🖼 Photo se PDF / Photo Compress", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { imgPdfPicker.launch(arrayOf("image/*")) }) { Text("Photos → PDF") }
                    OutlinedButton(onClick = { compPicker.launch(arrayOf("image/*")) }) { Text("Photo Compress") }
                }
                Text("Compress quality: ${compQuality.toInt()}%", style = MaterialTheme.typography.bodySmall)
                Slider(value = compQuality, onValueChange = { compQuality = it }, valueRange = 10f..100f)
                Out(imgPdfOut)
                Out(compOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Calculators
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("🧮 Calculators", style = MaterialTheme.typography.titleSmall)
                Text("EMI", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = emiP, onValueChange = { emiP = it }, label = { Text("Loan ₹") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = emiR, onValueChange = { emiR = it }, label = { Text("Byaaj %") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = emiM, onValueChange = { emiM = it }, label = { Text("Mahine") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Button(onClick = {
                    calcOut = StudyTools.emi(emiP.toDoubleOrNull() ?: 0.0, emiR.toDoubleOrNull() ?: 0.0, emiM.toIntOrNull() ?: 0)
                }) { Text("EMI nikalo") }
                Spacer(Modifier.height(8.dp))
                Text("GST", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = gstAmt, onValueChange = { gstAmt = it }, label = { Text("Amount ₹") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = gstRate, onValueChange = { gstRate = it }, label = { Text("GST %") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { calcOut = StudyTools.gst(gstAmt.toDoubleOrNull() ?: 0.0, gstRate.toDoubleOrNull() ?: 18.0, false) }) { Text("GST jodo") }
                    OutlinedButton(onClick = { calcOut = StudyTools.gst(gstAmt.toDoubleOrNull() ?: 0.0, gstRate.toDoubleOrNull() ?: 18.0, true) }) { Text("GST hatao") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Percentage / Umar / Date Fark", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = pctPart, onValueChange = { pctPart = it }, label = { Text("Marks") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = pctTotal, onValueChange = { pctTotal = it }, label = { Text("Total") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Button(onClick = { calcOut = "Percentage: " + StudyTools.percentage(pctPart.toDoubleOrNull() ?: 0.0, pctTotal.toDoubleOrNull() ?: 0.0) }) { Text("%") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dob, onValueChange = { dob = it }, label = { Text("Janamdin DD/MM/YYYY") }, modifier = Modifier.weight(1f), singleLine = true)
                    Button(onClick = { calcOut = StudyTools.age(dob) }) { Text("Umar") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = dateFrom, onValueChange = { dateFrom = it }, label = { Text("Pehli date") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = dateTo, onValueChange = { dateTo = it }, label = { Text("Dusri date") }, modifier = Modifier.weight(1f), singleLine = true)
                    Button(onClick = { calcOut = StudyTools.dateDiff(dateFrom, dateTo) }) { Text("Fark") }
                }
                Out(calcOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Unit Converter
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("📏 Unit Converter", style = MaterialTheme.typography.titleSmall)
                Text("Units: mm, cm, m, km, inch, foot, g, kg, ton, pound, C, F", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = unitVal, onValueChange = { unitVal = it }, label = { Text("Value") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = unitFrom, onValueChange = { unitFrom = it }, label = { Text("Se") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = unitTo, onValueChange = { unitTo = it }, label = { Text("Me") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Button(onClick = { unitOut = StudyTools.convertUnit(unitVal.toDoubleOrNull() ?: 0.0, unitFrom.trim(), unitTo.trim()) }) { Text("Convert") }
                Out(unitOut)
            }
        }
        Spacer(Modifier.height(10.dp))

        // Pomodoro Timer
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("⏰ Padhai Timer (25 minute)", style = MaterialTheme.typography.titleSmall)
                Text(
                    "%02d:%02d".format(timerLeft / 60, timerLeft % 60),
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = FontFamily.Monospace
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { timerRunning = !timerRunning }) { Text(if (timerRunning) "Ruko" else "Shuru") }
                    OutlinedButton(onClick = { timerRunning = false; timerLeft = 25 * 60 }) { Text("Reset") }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
