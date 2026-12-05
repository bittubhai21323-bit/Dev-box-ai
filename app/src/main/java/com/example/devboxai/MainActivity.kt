package com.example.devboxai

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.devboxai.ui.DevBoxBackground
import com.example.devboxai.ui.screens.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Boss's rule: app open karte hi mic ON. DevBoxApp also tries this,
        // but a background FGS start can be blocked — starting from the
        // foreground Activity always works. Starting an already-running
        // service is harmless (it just re-runs onStartCommand).
        try {
            startForegroundService(Intent(this, com.example.devboxai.voice.WakeWordService::class.java))
        } catch (_: Exception) {}
        // Dark scheme so light text stays readable over the full-screen
        // hacker photo background (Boss, 2026-12-01).
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Root() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root() {
    val nav = rememberNavController()
    val context = LocalContext.current

    val items = remember {
        listOf(
            Triple("hud",          "HUD",     Icons.Default.Radar),
            Triple("chat",         "AI",      Icons.Default.Chat),
            Triple("security",     "Shield",  Icons.Default.Shield),
            Triple("scanner",      "Scanner", Icons.Default.DocumentScanner),
            Triple("hacker",       "Hack",    Icons.Default.BugReport),
            Triple("seekho",       "Seekho",  Icons.Default.School),
            Triple("padhai",       "Padhai",  Icons.Default.MenuBook),
            Triple("productivity", "Tasks",   Icons.Default.CheckCircle),
            Triple("files",        "Files",   Icons.Default.Folder),
            Triple("termux",       "CLI",     Icons.Default.Terminal),
            Triple("apk",          "APK",     Icons.Default.Android),
            Triple("soedit",       ".so",     Icons.Default.Code),
            Triple("datview",      ".dat",    Icons.Default.Description),
            Triple("fileedit",     "Editor",  Icons.Default.Edit),
            Triple("selfheal",     "Heal",    Icons.Default.BuildCircle),
            Triple("settings",     "Set",     Icons.Default.Settings)
        )
    }

    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    // -1 = koi tab selected nahi (terminal/remote/firebase_setup drawer me nahi hain) —
    // pehle coerceAtLeast(0) se un pages par bhi HUD highlighted dikhta tha.
    val selected = items.indexOfFirst { it.first == current }

    // Bottom-nav style navigation: keep each tab's state saved so switching
    // pages does not restart the previous page from scratch.
    fun goTab(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        // Mic permission milte hi wake-word service phir se start karo —
        // pehle permission se pehle start hone par service foreground nahi
        // ban pati thi aur Android use maar deta tha (mic band lagta tha).
        // Bina mic permission ke microphone-type FGS start karne se service
        // SecurityException se marti hai, isliye sirf granted par start karo.
        if (grants[Manifest.permission.RECORD_AUDIO] == true) {
            try {
                context.startForegroundService(
                    Intent(context, com.example.devboxai.voice.WakeWordService::class.java)
                )
            } catch (_: Exception) {}
        }
    }

    // License gate (Boss, 2026-12-05): bina sahi key ke app nahi khulega.
    // Boss (Firebase Admin login) hamesha andar; buyer ko key chahiye.
    // quickLicensed() prefs padhta-likhta hai (effectiveNow anchor save karta
    // hai) — composition ke andar side-effect na ho, isliye check LaunchedEffect
    // me karo. rememberSaveable taaki rotation par loading flash na aaye.
    var licensed by rememberSaveable { mutableStateOf(false) }
    var licenseChecked by rememberSaveable { mutableStateOf(false) }
    var showFirebaseSetup by rememberSaveable { mutableStateOf(false) }
    val licenseScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (!licenseChecked) {
            licensed = if (com.example.devboxai.license.LicenseManager.quickLicensed(context)) true
            else com.example.devboxai.license.LicenseManager.verifySaved(context) is
                com.example.devboxai.license.LicenseManager.Result.Licensed
            licenseChecked = true
        }
    }
    if (!licenseChecked) {
        // Check chalne tak app ki UI flash na ho — sirf loading dikhao
        DevBoxBackground {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("License check ho raha hai...")
            }
        }
        return
    }
    if (!licensed) {
        DevBoxBackground {
            if (showFirebaseSetup) {
                com.example.devboxai.ui.screens.FirebaseSetupScreen(onDone = {
                    showFirebaseSetup = false
                    try { (context.applicationContext as DevBoxApp).restartFirebase() } catch (_: Exception) {}
                    licenseScope.launch {
                        val r = com.example.devboxai.license.LicenseManager.verifySaved(context)
                        licensed = r is com.example.devboxai.license.LicenseManager.Result.Licensed
                    }
                })
            } else {
                com.example.devboxai.ui.screens.LicenseScreen(
                    onLicensed = { licensed = true },
                    onOpenFirebaseSetup = { showFirebaseSetup = true }
                )
            }
        }
        return
    }

    // Purani version block (Boss, 2026-12-05): Remote Config me min_version_code
    // set ho to usse purani app nahi chalegi — naya update karna padega.
    var updateRequired by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val rcm = com.example.devboxai.firebase.RemoteConfigManager()
            rcm.init()
            // Security (2026-12-05): fetch fail/offline par bhi purana dekha gaya
            // min_version_code yaad rakho, taaki block bypass na ho.
            val store = SettingsStore(context)
            val fetchedMinV = rcm.flags.value.minVersionCode
            if (fetchedMinV > store.minVersionCodeSeen) store.minVersionCodeSeen = fetchedMinV
            val minV = maxOf(fetchedMinV, store.minVersionCodeSeen)
            val myV = try {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
            } catch (_: Exception) { 0L }
            if (minV > 0 && myV in 1 until minV) updateRequired = true
        } catch (_: Exception) {}
        // Background me server se dobara check — key band ho gayi ho to lock ho jaye.
        if (licensed) {
            val r = com.example.devboxai.license.LicenseManager.verifySaved(context)
            if (r is com.example.devboxai.license.LicenseManager.Result.Denied &&
                !r.reason.contains("jawab nahi aaya") && !r.reason.contains("connect nahi")
            ) licensed = false
        }
    }
    if (updateRequired) {
        DevBoxBackground {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Naya Update Zaroori Hai", fontSize = 22.sp)
                Spacer(Modifier.height(12.dp))
                Text("DevBox ka naya version aa gaya hai. Purani version band kar di gayi hai — naya update install karo.")
                Spacer(Modifier.height(20.dp))
                // Bina button ke ye screen dead-end thi — user atka rehta tha.
                Button(onClick = { (context as? android.app.Activity)?.finish() }) {
                    Text("App band karo")
                }
            }
        }
        return
    }

    // Battery exemption sirf ek baar mango — pehle har app-open/rotation par
    // Settings screen khul jati thi, mana karne wale user ke liye loop ban gaya tha.
    var batteryAsked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        // Sirf wahi permission mango jo abhi mili nahi hai — mili hui dobara
        // mangne par bhi system dialog flicker karta tha.
        val missing = perms.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        // Keep the background voice service alive: ask for battery-optimization exemption once
        if (!batteryAsked) {
            batteryAsked = true
            try {
                val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
                if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                            .setData(android.net.Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            } catch (_: Exception) {}
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            // Hacker photo behind the drawer too — no white anywhere (Boss, 2026-12-01)
            ModalDrawerSheet(drawerContainerColor = Color.Transparent) {
                DevBoxBackground {
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("DevBox AI", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.padding(4.dp))
                            Text("Menu", style = MaterialTheme.typography.bodySmall)
                        }
                        items.forEachIndexed { i, (route, label, icon) ->
                            NavigationDrawerItem(
                                label = { Text(label) },
                                icon = { Icon(icon, label) },
                                selected = selected == i,
                                onClick = {
                                    goTab(route)
                                    scope.launch { drawerState.close() }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    ) {
    // Full-screen hacker photo behind EVERYTHING (top bar + all sections)
    DevBoxBackground {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.avatar),
                            contentDescription = "Menu",
                            modifier = Modifier.size(36.dp).clip(CircleShape)
                                .clickable { scope.launch { drawerState.open() } },
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("DevBox AI", fontSize = 18.sp,
                            style = MaterialTheme.typography.titleMedium)
                    }
                },
                actions = {
                    IconButton(onClick = { nav.navigate("terminal") { launchSingleTop = true } }) {
                        Icon(Icons.Default.Terminal, "Kali Terminal")
                    }
                    IconButton(onClick = { nav.navigate("firebase_setup") { launchSingleTop = true } }) {
                        Icon(Icons.Default.Cloud, "Firebase")
                    }
                    IconButton(onClick = { nav.navigate("remote") { launchSingleTop = true } }) {
                        Icon(Icons.Default.Public, "Live")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { pad ->
        NavHost(nav, startDestination = "hud", modifier = Modifier.padding(pad)) {
            composable("hud")          { HudScreen(
                onOpenTerminal = { nav.navigate("terminal") { launchSingleTop = true } },
                onNavigate = { route -> goTab(route) }
            ) }
            composable("terminal")     { TerminalScreen() }
            composable("chat")         { ChatScreen() }
            composable("security")     { SecurityScreen() }
            composable("scanner")      { ScannerScreen() }
            composable("hacker")       { HackerToolsScreen() }
            composable("seekho")       { CyberLearnScreen() }
            composable("padhai")       { StudyScreen() }
            composable("productivity") { ProductivityScreen() }
            composable("files")        { FilesScreen() }
            composable("termux")       { TermuxToolsScreen() }
            composable("apk")          { ApkModderScreen() }
            composable("soedit")       { com.example.devboxai.ui.screens.SoEditorScreen() }
            composable("datview")      { com.example.devboxai.ui.screens.DatViewerScreen() }
            composable("fileedit")     { com.example.devboxai.ui.screens.FileEditorScreen() }
            composable("selfheal")     { SelfHealScreen() }
            composable("settings")     { SettingsScreen() }
            composable("remote") {
                RemoteScreen(onGoToSetup = {
                    nav.navigate("firebase_setup") { launchSingleTop = true }
                })
            }
            composable("firebase_setup") {
                FirebaseSetupScreen(onDone = { nav.popBackStack() })
            }
        }
    }
    }
    }
}
