package com.example.miniapplock

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
        targetPackage = intent.getStringExtra(EXTRA_TARGET_PKG)

        setContentView(R.layout.activity_pin)
        pinInput = findViewById(R.id.pin_input)
        findViewById<Button>(R.id.unlock_button).setOnClickListener { checkPin() }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        targetPackage = intent?.getStringExtra(EXTRA_TARGET_PKG)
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
        val pin = pinInput.text?.toString().orEmpty()
        if (pin.length != PIN_LENGTH || !pin.all { it in '0'..'9' }) {
            pinInput.error = getString(R.string.pin_error)
            return
        }

        if (pin != prefs.pin) {
            pinInput.error = getString(R.string.pin_wrong)
            pinInput.text?.clear()
            return
        }

        cancelStopCheck()
        unlocked = true
        targetPackage?.let { prefs.setUnlockedPackage(it) }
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
