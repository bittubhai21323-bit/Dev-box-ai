package com.example.devboxai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class Lesson(val title: String, val body: String)

private val LESSONS = listOf(
    Lesson(
        "1. Networking Basics — IP, Port, DNS",
        """
        • IP Address = internet par har device ka "ghar ka pata" (jaise 192.168.1.5).
        • Port = us ghar ke darwaze. Website ka darwaza 80/443, SSH ka 22.
        • DNS = phonebook. "google.com" ko IP me badalta hai.
        • Ping = "bhai, tu hai?" — jawab aaya to device online hai.
        Try karo: Hack tab me DNS Lookup aur Port Checker chalao.
        """.trimIndent()
    ),
    Lesson(
        "2. Linux / Termux Commands",
        """
        • ls — files dekho        • cd folder — andar jao
        • pwd — kahan ho          • mkdir naam — folder banao
        • cat file — file padho   • nano file — file likho
        • ping 1.1.1.1 — internet check
        • whois example.com — website kiski hai
        Ye commands DevBox ke CLI tab me bhi chalte hain.
        """.trimIndent()
    ),
    Lesson(
        "3. Phishing Pehchanna (5 Nishaniyan)",
        """
        1. "Turant karo warna account band!" — darana.
        2. Link me spelling galat — paytm ki jagah paytm-verify.xyz.
        3. OTP / PIN / password mangna — asli company kabhi nahi mangti.
        4. "Prize jeet gaye!" — bina khele prize = fraud.
        5. Ajeeb number se bank ka message — bank ka sender naam hota hai (jaise VM-HDFCBK).
        Shak ho to Hack tab ke Scam Checker me paste karo.
        """.trimIndent()
    ),
    Lesson(
        "4. Password Safety",
        """
        • Har account ka alag password rakho.
        • 12+ characters, bade-chhote akshar + number + symbol.
        • Naam, janamdin, mobile number password me mat rakho.
        • 2-Step Verification (2FA) har jagah ON karo — Google, WhatsApp, bank.
        • Password leak check Hack tab me hai — purane password test karo.
        """.trimIndent()
    ),
    Lesson(
        "5. WiFi Safety",
        """
        • Open (bina password) WiFi par bank/UPI ka kaam mat karo.
        • Ghar ke WiFi ka password strong rakho, WPS band rakho.
        • WiFi Scanner (Hack tab) se dekho aas-paas kaun se network open hain.
        • Apna router ka admin password "admin" mat rakho — badal do.
        """.trimIndent()
    ),
    Lesson(
        "6. Fraud Call/SMS Se Bachav",
        """
        • Bank, police, bijli board — koi bhi call par OTP nahi mangta.
        • "Account band ho jayega" = fraud ki pehchan.
        • Anjaan link par click mat karo, anjaan APK install mat karo.
        • Call par paisa mangne wala pehle gharwalo se confirm karo.
        • Fraud ho jaye to turant 1930 par call karo (Cyber Crime Helpline).
        """.trimIndent()
    ),
    Lesson(
        "7. TryHackMe Roadmap (Seekhne Ka Rasta)",
        """
        Step 1: Pre Security path — computer/network ki neev.
        Step 2: Complete Beginner — Linux + hacking basics.
        Step 3: Jr Penetration Tester — asli practice rooms.
        Roz 1 room karo, jo seekha use Termux me khud chalakar dekho.
        Sirf practice rooms (TryHackMe) par hi try karo — dusro ki website par kabhi nahi, wo illegal hai.
        """.trimIndent()
    ),
    Lesson(
        "8. Apne Phone Ki Suraksha",
        """
        • Screen lock (PIN/fingerprint) hamesha rakho.
        • Apps sirf Play Store se lo; anjaan APK = khatra.
        • Har app ki permission dekho — torch app ko contacts kyun chahiye?
        • App Permission Audit (Hack tab) chalao aur faltu apps hatao.
        • Google account par 2FA ON rakho — wahi tumhare phone ki chaabi hai.
        """.trimIndent()
    )
)

@Composable
fun CyberLearnScreen() {
    var openIndex by rememberSaveable { mutableStateOf(-1) }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("🎓 Cyber Security Seekho", style = MaterialTheme.typography.titleMedium)
        Text(
            "Chhote-chhote lessons, aasan bhasha me. Ek lesson padho, phir Hack tab me khud try karo.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))

        LESSONS.forEachIndexed { i, lesson ->
            Card(
                Modifier.fillMaxWidth().clickable { openIndex = if (openIndex == i) -1 else i }
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        (if (openIndex == i) "▾ " else "▸ ") + lesson.title,
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (openIndex == i) {
                        Spacer(Modifier.height(8.dp))
                        Text(lesson.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(6.dp))
    }
}
