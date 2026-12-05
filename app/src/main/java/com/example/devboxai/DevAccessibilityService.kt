package com.example.devboxai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.devboxai.security.ProcessGuardian
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DevAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var guardian: ProcessGuardian? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val app = application as DevBoxApp
        guardian = ProcessGuardian(this, app.db.blockedAppDao(), app.db.securityLogDao())
        // Boss's rule: accessibility ON = mic hamesha ON. Whenever Android
        // (re)connects this service, make sure the always-on wake-word mic
        // is running too. Starting an already-running service is harmless.
        try {
            startForegroundService(Intent(this, com.example.devboxai.voice.WakeWordService::class.java))
        } catch (_: Exception) {}
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        scope.launch {
            val blocked = guardian?.onForegroundAppChanged(pkg) ?: false
            if (blocked) {
                val label = try {
                    val pm = packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) { pkg }

                scope.launch(Dispatchers.Main) {
                    globalHome()
                    NotificationHelper.show(
                        this@DevAccessibilityService,
                        "🚫 Blocked",
                        "$label is on your block list"
                    )
                }
            }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        // Scope kabhi cancel nahi hota tha — mare hue service ke coroutines
        // baad me global action/notification chalane ki koshish karte the.
        scope.cancel()
        if (instance === this) instance = null
        guardian = null
        super.onDestroy()
    }

    fun root(): AccessibilityNodeInfo? = rootInActiveWindow
    fun currentPackage(): String? {
        val root = rootInActiveWindow ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            try { root.recycle() } catch (_: Exception) {}
        }
    }

    // Milne wale baaki nodes recycle karo (API <33 par node pool leak hota
    // tha); pehla node caller ki zimmedari hai.
    fun findText(text: String): AccessibilityNodeInfo? {
        val list = rootInActiveWindow?.findAccessibilityNodeInfosByText(text) ?: return null
        val first = list.firstOrNull()
        list.drop(1).forEach { try { it.recycle() } catch (_: Exception) {} }
        return first
    }

    fun findViewId(id: String): AccessibilityNodeInfo? {
        val list = rootInActiveWindow?.findAccessibilityNodeInfosByViewId(id) ?: return null
        val first = list.firstOrNull()
        list.drop(1).forEach { try { it.recycle() } catch (_: Exception) {} }
        return first
    }

    fun clickNode(node: AccessibilityNodeInfo?): Boolean {
        var n = node ?: return false
        while (true) {
            if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = n.parent ?: return false
        }
    }

    fun setTextOnFocused(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isEditable) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                try { focused.recycle() } catch (_: Exception) {}
            }
        } finally {
            try { root.recycle() } catch (_: Exception) {}
        }
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y); lineTo(x, y) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(),
            null, null
        )
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build(),
            null, null
        )
    }

    fun globalBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun globalHome() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun globalRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun globalNotifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
    fun globalQuickSettings() = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
    fun globalPowerDialog() = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
    fun globalLockScreen() = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    fun globalScreenshot(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= 30) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        else false

    fun readScreenText(): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        try {
            walk(root, sb)
        } finally {
            try { root.recycle() } catch (_: Exception) {}
        }
        return sb.toString().trim()
    }

    private fun walk(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (node == null) return
        // Badi screen (WebView/list) par bina seema ke string banti thi —
        // caller sirf pehle 800 chars use karta hai, 4000 par ruk jao.
        if (sb.length > 4000) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { sb.append(it).append("\n") }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { sb.append(it).append("\n") }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                walk(child, sb)
            } finally {
                try { child.recycle() } catch (_: Exception) {}
            }
            if (sb.length > 4000) return
        }
    }

    companion object {
        @Volatile var instance: DevAccessibilityService? = null
            private set
        fun isRunning(): Boolean = instance != null
    }
}
