package com.example.miniapplock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

class LockAccessibilityService : AccessibilityService() {

    private lateinit var prefs: LockPrefs
    private var lastPackage: String? = null
    private var lastAttemptPackage: String? = null
    private var lastAttemptAt = 0L
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            if (!::prefs.isInitialized) return

            // Locking the screen always ends the temporary unlock.
            invalidateUnlock()
            lastPackage = null
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = LockPrefs(this)

        // Do not clear a valid unlock only because the service reconnected.
        resetState(clearUnlock = false)
        registerScreenOffReceiver()

        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::prefs.isInitialized) return
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return

        // These packages are part of the gate flow or transient UI. They must
        // never invalidate the unlock granted by PinActivity.
        if (isTransientPackage(packageName)) return

        val now = SystemClock.elapsedRealtime()

        if (packageName != lastPackage) {
            val previousPackage = lastPackage
            if (previousPackage != null &&
                prefs.unlockedPackage != null &&
                packageName != prefs.unlockedPackage
            ) {
                // A switch to another real application ends the unlock.
                invalidateUnlock()
            }
            lastPackage = packageName
            lastAttemptPackage = null
            lastAttemptAt = 0L
        }

        if (!prefs.isProtected(packageName)) return
        if (!prefs.hasCredential) return
        if (isUnlockValid(packageName, now)) return

        if (packageName == lastAttemptPackage && now - lastAttemptAt < DEBOUNCE_MS) return
        lastAttemptPackage = packageName
        lastAttemptAt = now

        val intent = Intent(this, PinActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(PinActivity.EXTRA_TARGET_PKG, packageName)
        startActivity(intent)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            unregisterReceiver(screenOffReceiver)
            screenOffReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenOffReceiverRegistered = true
    }

    private fun isTransientPackage(packageName: String): Boolean {
        if (packageName == this.packageName) return true
        if (packageName == SYSTEM_UI_PACKAGE) return true
        return isKeyboardPackage(packageName)
    }

    private fun isKeyboardPackage(packageName: String): Boolean {
        val name = packageName.lowercase()
        return name.contains("inputmethod") ||
            name.contains("keyboard") ||
            name.contains(".ime") ||
            name.startsWith("com.android.ime")
    }

    private fun isUnlockValid(packageName: String, now: Long): Boolean {
        if (prefs.unlockedPackage == packageName) return true
        val unlockedAt = prefs.lastUnlockAt
        val elapsed = now - unlockedAt
        return prefs.lastUnlockedPackage == packageName &&
            unlockedAt > 0L &&
            elapsed >= 0L &&
            elapsed < LockPrefs.UNLOCK_GRACE_MS
    }

    private fun invalidateUnlock() {
        prefs.setUnlockedPackage(null)
        prefs.clearUnlockHistory()
        lastAttemptPackage = null
        lastAttemptAt = 0L
    }

    private fun resetState(clearUnlock: Boolean) {
        if (clearUnlock && ::prefs.isInitialized) {
            invalidateUnlock()
        }
        lastPackage = null
        lastAttemptPackage = null
        lastAttemptAt = 0L
    }

    companion object {
        private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        private const val DEBOUNCE_MS = 800L
    }
}
