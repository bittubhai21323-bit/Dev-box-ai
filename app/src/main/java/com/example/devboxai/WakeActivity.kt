package com.example.devboxai

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager

/**
 * "Lock kholo / screen on karo" voice command ke liye transparent activity.
 * Screen ON karti hai aur agar lock sirf swipe wala hai (PIN/pattern nahi)
 * to use dismiss kar deti hai. PIN/pattern/fingerprint wala lock koi app
 * nahi khol sakta — ye Android ki security hai.
 */
class WakeActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val finishRunnable = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        try {
            val km = getSystemService(KeyguardManager::class.java)
            if (km != null && km.isKeyguardLocked && !km.isKeyguardSecure &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ) {
                km.requestDismissKeyguard(this, null)
            }
        } catch (_: Exception) {}
        handler.postDelayed(finishRunnable, 800)
    }

    override fun onDestroy() {
        // Pending finish() destroyed activity par na chale — callback hata do
        handler.removeCallbacks(finishRunnable)
        super.onDestroy()
    }
}
