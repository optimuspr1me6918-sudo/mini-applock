package com.example.miniapplock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

class LockAccessibilityService : AccessibilityService() {

    private lateinit var prefs: LockPrefs
    private var lastPackage: String? = null
    private var lastAttemptPackage: String? = null
    private var lastAttemptAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = LockPrefs(this)

        // A service restart must not keep a stale temporary unlock.
        resetState(clearUnlock = true)

        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::prefs.isInitialized) return
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        if (packageName == this.packageName) return

        // Keyguard, recents and the notification shade all belong to SystemUI.
        // They cannot be locked themselves, but they must invalidate a temporary
        // unlock so that returning to a protected app asks for the PIN again.
        if (packageName == SYSTEM_UI_PACKAGE) {
            if (lastPackage != SYSTEM_UI_PACKAGE) {
                resetState(clearUnlock = true)
                lastPackage = SYSTEM_UI_PACKAGE
            }
            return
        }

        // Any real app switch clears the temporary unlock, including switching
        // to the home screen or to another protected package.
        if (packageName != lastPackage) {
            prefs.setUnlockedPackage(null)
            lastPackage = packageName
            lastAttemptPackage = null
            lastAttemptAt = 0L
        }

        if (!prefs.isProtected(packageName)) return
        if (prefs.pin == null) return
        if (prefs.unlockedPackage == packageName) return

        val now = SystemClock.elapsedRealtime()
        if (packageName == lastAttemptPackage && now - lastAttemptAt < DEBOUNCE_MS) return
        lastAttemptPackage = packageName
        lastAttemptAt = now

        val intent = Intent(this, PinActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(PinActivity.EXTRA_TARGET_PKG, packageName)
        startActivity(intent)
    }

    override fun onInterrupt() = Unit

    private fun resetState(clearUnlock: Boolean) {
        if (clearUnlock && ::prefs.isInitialized) {
            prefs.setUnlockedPackage(null)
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
