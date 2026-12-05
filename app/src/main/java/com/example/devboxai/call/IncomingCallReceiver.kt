package com.example.devboxai.call

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.devboxai.NotificationHelper
import com.example.devboxai.SettingsStore
import com.example.devboxai.voice.TtsHelper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Call aane par DevBox bolta hai: "Boss, Bihar se call aa raha hai"
 * (agar number contacts me hai to naam bhi bolta hai).
 *
 * Ye LIVE location nahi hai — number ke circle/state ka andaza hai.
 * PhoneLocation.kt me iski detail likhi hai.
 */
class IncomingCallReceiver : BroadcastReceiver() {

    companion object {
        @Volatile private var lastNumber: String? = null
        @Volatile private var lastTimeMs: Long = 0
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            if (state != TelephonyManager.EXTRA_STATE_RINGING) return

            @Suppress("DEPRECATION")
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            if (number.isNullOrBlank()) return

            // PHONE_STATE broadcast ek hi call par kai baar aata hai — dedupe
            val now = System.currentTimeMillis()
            if (number == lastNumber && now - lastTimeMs < 30_000) return
            lastNumber = number
            lastTimeMs = now

            // Pehle TTS engine bana ke chhod diya jata tha: (1) har call par
            // ek TextToSpeech leak, (2) onReceive khatm hote hi process mar
            // sakta tha — awaaz aksar aati hi nahi thi, (3) contacts query
            // main thread par hoti thi. Ab goAsync + background thread par
            // sab hota hai aur bolna khatm hote hi engine shutdown ho jata hai.
            val appContext = context.applicationContext
            val pending = goAsync()
            Thread {
                try {
                    announce(appContext, number)
                } catch (_: Exception) {
                    // SelfHeal philosophy: receiver kabhi crash na kare
                } finally {
                    pending.finish()
                }
            }.start()
        } catch (_: Exception) {
            // SelfHeal philosophy: receiver kabhi crash na kare
        }
    }

    private fun announce(context: Context, number: String) {
        val location = PhoneLocation.locationFor(number)
        val name = contactName(context, number)

        val spoken = if (name != null) {
            "Boss, $name ka call aa raha hai, $location se"
        } else {
            "Boss, $location se call aa raha hai"
        }

        try {
            NotificationHelper.show(
                context,
                "📞 Call — $location",
                if (name != null) "$name ($number)" else number
            )
        } catch (_: Exception) {}

        val tts = TtsHelper(context)
        val done = CountDownLatch(1)
        tts.onSpeechDone = { done.countDown() }
        try { tts.speak(spoken) } catch (_: Exception) { done.countDown() }

        // Auto-answer (sirf jab Boss ne Settings/voice se ON kiya ho):
        // call utha kar speaker ON karke greeting bolta hai.
        var autoAnswered = false
        try {
            if (SettingsStore(context).autoAnswerCalls &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)
                    == PackageManager.PERMISSION_GRANTED
            ) {
                val tm = context.getSystemService(TelecomManager::class.java)
                tm?.acceptRingingCall()
                val am = context.getSystemService(AudioManager::class.java)
                // Audio mode system khud sambhalta hai — haath se MODE_IN_CALL
                // set karna routing bigaad sakta tha, isliye hata diya.
                @Suppress("DEPRECATION")
                am?.isSpeakerphoneOn = true
                autoAnswered = true
            }
        } catch (_: Exception) {}

        // Announcement khatm hone ka intezaar (max 8s), phir engine band
        try { done.await(8, TimeUnit.SECONDS) } catch (_: Exception) {}
        tts.shutdown()

        if (autoAnswered) {
            val greetTts = TtsHelper(context)
            val greetDone = CountDownLatch(1)
            greetTts.onSpeechDone = { greetDone.countDown() }
            try {
                greetTts.speak("Namaste, Boss abhi busy hain. Aap apna message bol dijiye.")
            } catch (_: Exception) { greetDone.countDown() }
            try { greetDone.await(8, TimeUnit.SECONDS) } catch (_: Exception) {}
            greetTts.shutdown()
        }
    }

    private fun contactName(context: Context, number: String): String? {
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED
            ) return null
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) return c.getString(0)
            }
        } catch (_: Exception) {}
        return null
    }
}
