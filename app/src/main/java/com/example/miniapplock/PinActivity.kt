package com.example.miniapplock

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.Toast

class PinActivity : Activity() {

    private lateinit var prefs: LockPrefs
    private lateinit var pinInput: EditText
    private val handler = Handler(Looper.getMainLooper())

    private var targetPackage: String? = null
    private var unlocked = false
    private var leaving = false
    private var resumed = false
    private var stopCheck: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        prefs = LockPrefs(this)
        targetPackage = intent?.getStringExtra(EXTRA_TARGET_PKG)
            ?.takeIf { it.isNotBlank() }

        // Without a saved PIN there is nothing to ask for. Leave the protected
        // screen instead of showing a gate that can never be passed.
        if (prefs.pin == null) {
            goHomeAndFinish()
            return
        }

        // A duplicate launch right after a successful PIN must not flash the
        // gate again over the app the user just unlocked.
        if (alreadyUnlocked(targetPackage)) {
            unlocked = true
            finish()
            return
        }

        setContentView(R.layout.activity_pin)
        pinInput = findViewById(R.id.pin_input)
        findViewById<Button>(R.id.unlock_button).setOnClickListener { checkPin() }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.getStringExtra(EXTRA_TARGET_PKG)
            ?.takeIf { it.isNotBlank() }
            ?.let { targetPackage = it }

        unlocked = false
        leaving = false
        resumed = true
        cancelStopCheck()

        if (prefs.pin == null) {
            goHomeAndFinish()
            return
        }

        if (alreadyUnlocked(targetPackage)) {
            unlocked = true
            clearInput()
            finish()
            return
        }

        clearInput()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        cancelStopCheck()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    private fun checkPin() {
        val savedPin = prefs.pin
        if (savedPin == null) {
            goHomeAndFinish()
            return
        }

        val pin = pinInput.text?.toString().orEmpty()
        if (pin.length != PIN_LENGTH || !pin.all { it in '0'..'9' }) {
            pinInput.error = getString(R.string.pin_error)
            return
        }

        if (pin != savedPin) {
            pinInput.error = getString(R.string.pin_wrong)
            pinInput.text?.clear()
            return
        }

        cancelStopCheck()
        unlocked = true
        targetPackage?.let { prefs.recordUnlock(it) }
        finish()
    }

    override fun onBackPressed() {
        goHomeAndFinish()
    }

    override fun onStop() {
        super.onStop()
        resumed = false
        if (unlocked || leaving || isFinishing || isChangingConfigurations) return
        scheduleStopCheck()
    }

    override fun onDestroy() {
        cancelStopCheck()
        super.onDestroy()
    }

    private fun alreadyUnlocked(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (prefs.unlockedPackage == packageName) return true

        val unlockedAt = prefs.lastUnlockAt
        if (prefs.lastUnlockedPackage != packageName || unlockedAt <= 0L) return false
        val elapsed = SystemClock.elapsedRealtime() - unlockedAt
        return elapsed >= 0L && elapsed < LockPrefs.UNLOCK_GRACE_MS
    }

    private fun clearInput() {
        if (!::pinInput.isInitialized) return
        pinInput.text?.clear()
        pinInput.error = null
    }

    private fun scheduleStopCheck() {
        val runnable = Runnable {
            stopCheck = null
            if (!unlocked && !leaving && !resumed && !isFinishing && !isDestroyed) {
                goHomeAndFinish()
            }
        }
        stopCheck = runnable
        handler.postDelayed(runnable, STOP_GRACE_MS)
    }

    private fun cancelStopCheck() {
        stopCheck?.let { handler.removeCallbacks(it) }
        stopCheck = null
    }

    private fun goHomeAndFinish() {
        if (leaving || unlocked) return
        leaving = true
        cancelStopCheck()

        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.home_not_available, Toast.LENGTH_SHORT).show()
        }

        finish()
    }

    companion object {
        const val EXTRA_TARGET_PKG = "target_pkg"
        private const val PIN_LENGTH = 4
        private const val STOP_GRACE_MS = 500L
    }
}
