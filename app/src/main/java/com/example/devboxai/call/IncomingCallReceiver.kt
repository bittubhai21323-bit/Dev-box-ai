package com.example.devboxai.call

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.devboxai.NotificationHelper
import com.example.devboxai.SettingsStore
import com.example.devboxai.voice.TtsHelper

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

            val location = PhoneLocation.locationFor(number)
            val name = contactName(context, number)

            val spoken = if (name != null) {
                "Boss, $name ka call aa raha hai, $location se"
            } else {
                "Boss, $location se call aa raha hai"
            }
            try {
                TtsHelper(context).speak(spoken)
            } catch (_: Exception) {}

            try {
                NotificationHelper.show(
                    context,
                    "📞 Call — $location",
                    if (name != null) "$name ($number)" else number
                )
            } catch (_: Exception) {}

            // Auto-answer (sirf jab Boss ne Settings/voice se ON kiya ho):
            // call utha kar speaker ON karke greeting bolta hai.
            try {
                if (SettingsStore(context).autoAnswerCalls &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)
                        == PackageManager.PERMISSION_GRANTED
                ) {
                    val tm = context.getSystemService(TelecomManager::class.java)
                    tm?.acceptRingingCall()
                    val am = context.getSystemService(AudioManager::class.java)
                    am?.mode = AudioManager.MODE_IN_CALL
                    @Suppress("DEPRECATION")
                    am?.isSpeakerphoneOn = true
                    Handler(Looper.getMainLooper()).postDelayed({
                        try {
                            TtsHelper(context).speak(
                                "Namaste, Boss abhi busy hain. Aap apna message bol dijiye."
                            )
                        } catch (_: Exception) {}
                    }, 1500)
                }
            } catch (_: Exception) {}
        } catch (_: Exception) {
            // SelfHeal philosophy: receiver kabhi crash na kare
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
