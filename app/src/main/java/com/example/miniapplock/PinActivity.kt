package com.example.miniapplock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class PinActivity : FragmentActivity() {

    private lateinit var prefs: LockPrefs
    private lateinit var pinDots: PinDotsView
    private lateinit var pinKeypad: View
    private lateinit var patternView: PatternLockView
    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var messageText: TextView
    private lateinit var biometricButton: Button
    private lateinit var digitButtons: List<Button>

    private val handler = Handler(Looper.getMainLooper())
    private val enteredPin = StringBuilder()

    private var targetPackage: String? = null
    private var unlocked = false
    private var leaving = false
    private var resumed = false
    private var stopCheck: Runnable? = null
    private var patternBusy = false
    private var usingPattern = false
    private var biometricPromptActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        prefs = LockPrefs(this)
        targetPackage = intent?.getStringExtra(EXTRA_TARGET_PKG)?.takeIf { it.isNotBlank() }

        if (!prefs.hasCredential) {
            goHomeAndFinish()
            return
        }
        if (alreadyUnlocked(targetPackage)) {
            unlocked = true
            finish()
            return
        }

        setContentView(R.layout.activity_pin)
        bindViews()
        configureMode()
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

        if (!prefs.hasCredential) {
            goHomeAndFinish()
            return
        }
        if (alreadyUnlocked(targetPackage)) {
            unlocked = true
            finish()
            return
        }

        clearInput()
        configureMode()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        cancelStopCheck()

        if (prefs.biometricEnabled && !biometricPromptActive && !unlocked) {
            launchBiometricPrompt()
        }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }

    private fun bindViews() {
        pinDots = findViewById(R.id.pin_dots)
        pinKeypad = findViewById(R.id.pin_keypad)
        patternView = findViewById(R.id.pattern_view)
        titleText = findViewById(R.id.pin_title)
        subtitleText = findViewById(R.id.pin_subtitle)
        messageText = findViewById(R.id.pin_message)
        biometricButton = findViewById(R.id.biometric_button)

        digitButtons = listOf(
            R.id.key_0, R.id.key_1, R.id.key_2, R.id.key_3, R.id.key_4,
            R.id.key_5, R.id.key_6, R.id.key_7, R.id.key_8, R.id.key_9,
        ).map { findViewById<Button>(it) }

        digitButtons.forEach { button ->
            button.setOnClickListener {
                onDigit(button.text.toString())
            }
        }
        findViewById<Button>(R.id.key_backspace).setOnClickListener {
            if (enteredPin.isNotEmpty()) {
                enteredPin.deleteCharAt(enteredPin.length - 1)
                refreshDots()
            }
        }
        findViewById<Button>(R.id.key_reset).setOnClickListener { clearInput() }
        findViewById<Button>(R.id.unlock_button).setOnClickListener { attemptUnlock() }
        biometricButton.setOnClickListener { launchBiometricPrompt() }

        patternView.setOnPatternListener(object : PatternLockView.OnPatternListener {
            override fun onPatternStarted() = Unit

            override fun onPatternChanged(pattern: List<Int>) = Unit

            override fun onPatternComplete(pattern: List<Int>) {
                if (patternBusy) return
                patternBusy = true
                if (prefs.verifyPattern(pattern)) {
                    completeUnlock()
                } else {
                    showMessage(getString(R.string.pattern_wrong))
                    handler.postDelayed({ patternBusy = false }, PATTERN_RETRY_MS)
                }
            }

            override fun onPatternTooShort(pointCount: Int) {
                showMessage(getString(R.string.pattern_too_short))
            }
        })
    }

    private fun configureMode() {
        usingPattern = prefs.lockMode == LockPrefs.MODE_PATTERN && prefs.hasPattern
        if (usingPattern) {
            titleText.setText(R.string.pattern_enter_title)
            pinKeypad.visibility = View.GONE
            pinDots.visibility = View.GONE
            patternView.visibility = View.VISIBLE
        } else {
            titleText.setText(R.string.pin_enter_title)
            pinKeypad.visibility = View.VISIBLE
            pinDots.visibility = View.VISIBLE
            patternView.visibility = View.GONE
            pinDots.configure(prefs.pinLength, enteredPin.length)
            refreshKeypad()
        }

        subtitleText.text = targetPackage?.let { getString(R.string.target_app, it) }.orEmpty()
        messageText.text = ""

        if (prefs.biometricEnabled) {
            biometricButton.visibility = View.VISIBLE
            launchBiometricPrompt()
        } else {
            biometricButton.visibility = View.GONE
        }
    }

    private fun launchBiometricPrompt() {
        if (biometricPromptActive || unlocked || isFinishing) return
        val biometricManager = BiometricManager.from(this)
        if (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            return
        }

        biometricPromptActive = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                biometricPromptActive = false
                completeUnlock()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                biometricPromptActive = false
                when (errorCode) {
                    BiometricPrompt.ERROR_LOCKOUT,
                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_CANCELED -> {
                        // Leave screen accessible for PIN/pattern
                    }
                    else -> showMessage(errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                // Keep trying or fall back to keypad
            }
        })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.fingerprint_title))
            .setSubtitle(getString(R.string.fingerprint_subtitle))
            .setNegativeButtonText(getString(R.string.fingerprint_negative))
            .build()

        try {
            prompt.authenticate(promptInfo)
        } catch (_: Exception) {
            biometricPromptActive = false
        }
    }

    private fun refreshKeypad() {
        val digits = (0..9).map { it.toString() }.toMutableList()
        if (prefs.shuffleDigits) digits.shuffle()
        digitButtons.forEachIndexed { index, button ->
            button.text = digits[index]
        }
    }

    private fun onDigit(digit: String) {
        if (enteredPin.length >= prefs.pinLength) return
        enteredPin.append(digit)
        refreshDots()

        if (enteredPin.length == prefs.pinLength) {
            attemptUnlock()
        }
    }

    private fun refreshDots() {
        pinDots.configure(prefs.pinLength, enteredPin.length)
    }

    private fun attemptUnlock() {
        if (!usingPattern) {
            val pin = enteredPin.toString()
            if (pin.length != prefs.pinLength) {
                showMessage(getString(R.string.pin_error, prefs.pinLength))
                return
            }
            if (!prefs.verifyPin(pin)) {
                showMessage(getString(R.string.pin_wrong))
                enteredPin.setLength(0)
                refreshDots()
                refreshKeypad()
                return
            }
            completeUnlock()
        }
    }

    private fun completeUnlock() {
        cancelStopCheck()
        unlocked = true
        targetPackage?.let { prefs.recordUnlock(it) }
        finish()
    }

    private fun showMessage(text: String) {
        messageText.text = text
    }

    private fun clearInput() {
        enteredPin.setLength(0)
        if (::pinDots.isInitialized) refreshDots()
        if (::patternView.isInitialized) patternView.clear()
        if (::messageText.isInitialized) messageText.text = ""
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
        private const val STOP_GRACE_MS = 500L
        private const val PATTERN_RETRY_MS = 400L
    }
}
