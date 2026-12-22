package com.example.miniapplock

import android.content.Context
import android.os.SystemClock
import java.security.MessageDigest

class LockPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        if (!prefs.contains(KEY_INITIALIZED)) {
            prefs.edit()
                .putStringSet(KEY_PROTECTED_PACKAGES, setOf(DEFAULT_PROTECTED_PACKAGE))
                .putString(KEY_LOCK_MODE, MODE_PIN)
                .putInt(KEY_PIN_LENGTH, DEFAULT_PIN_LENGTH)
                .putBoolean(KEY_SHUFFLE_DIGITS, false)
                .putBoolean(KEY_INITIALIZED, true)
                .apply()
        }

        // Migrate a legacy plain PIN into the salted-hash representation.
        val legacyPin = prefs.getString(KEY_PIN_LEGACY, null)
        if (!legacyPin.isNullOrBlank() && prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()) {
            savePin(legacyPin, DEFAULT_PIN_LENGTH)
            prefs.edit().remove(KEY_PIN_LEGACY).apply()
        }
    }

    /** Non-null when a PIN credential is configured (value is a salted hash, not the PIN). */
    val pin: String?
        get() = prefs.getString(KEY_PIN_HASH, null)?.takeIf { it.isNotBlank() }

    val hasCredential: Boolean
        get() = pin != null || hasPattern

    val hasPattern: Boolean
        get() = !prefs.getString(KEY_PATTERN_HASH, null).isNullOrBlank()

    val lockMode: String
        get() = prefs.getString(KEY_LOCK_MODE, null)?.takeIf { it == MODE_PATTERN } ?: MODE_PIN

    val pinLength: Int
        get() = prefs.getInt(KEY_PIN_LENGTH, DEFAULT_PIN_LENGTH).coerceIn(MIN_PIN_LENGTH, MAX_PIN_LENGTH)

    val shuffleDigits: Boolean
        get() = prefs.getBoolean(KEY_SHUFFLE_DIGITS, false)

    val biometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    val unlockedPackage: String?
        get() = prefs.getString(KEY_UNLOCKED_PACKAGE, null)?.takeIf { it.isNotBlank() }

    val lastUnlockedPackage: String?
        get() = prefs.getString(KEY_LAST_UNLOCK_PACKAGE, null)?.takeIf { it.isNotBlank() }

    val lastUnlockAt: Long
        get() = prefs.getLong(KEY_LAST_UNLOCK_AT, 0L)

    val protectedPackages: Set<String>
        get() = prefs.getStringSet(KEY_PROTECTED_PACKAGES, null)?.toSet() ?: emptySet()

    /** Legacy setter kept for compatibility; stores a salted hash. */
    fun setPin(value: String?) {
        if (value.isNullOrBlank()) {
            prefs.edit()
                .remove(KEY_PIN_HASH)
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_LENGTH)
                .apply()
        } else {
            savePin(value, pinLength)
        }
    }

    fun savePin(value: String, length: Int) {
        if (value.length !in MIN_PIN_LENGTH..MAX_PIN_LENGTH || !value.all { it in '0'..'9' }) return
        val salt = newSalt()
        prefs.edit()
            .putString(KEY_PIN_HASH, hash(salt, value))
            .putString(KEY_PIN_SALT, salt)
            .putInt(KEY_PIN_LENGTH, length.coerceIn(MIN_PIN_LENGTH, MAX_PIN_LENGTH))
            .apply()
    }

    fun verifyPin(value: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return constantTimeEquals(expected, hash(salt, value))
    }

    fun setLockMode(mode: String) {
        prefs.edit()
            .putString(KEY_LOCK_MODE, if (mode == MODE_PATTERN) MODE_PATTERN else MODE_PIN)
            .apply()
    }

    fun setPinLength(length: Int) {
        prefs.edit()
            .putInt(KEY_PIN_LENGTH, length.coerceIn(MIN_PIN_LENGTH, MAX_PIN_LENGTH))
            .apply()
    }

    fun setShuffleDigits(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHUFFLE_DIGITS, enabled).apply()
    }

    fun savePattern(pattern: List<Int>) {
        if (pattern.size < PATTERN_MIN_POINTS) return
        val salt = newSalt()
        prefs.edit()
            .putString(KEY_PATTERN_HASH, hash(salt, pattern.joinToString(",")))
            .putString(KEY_PATTERN_SALT, salt)
            .apply()
    }

    fun verifyPattern(pattern: List<Int>): Boolean {
        val salt = prefs.getString(KEY_PATTERN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PATTERN_HASH, null) ?: return false
        return constantTimeEquals(expected, hash(salt, pattern.joinToString(",")))
    }

    fun setProtectedPackages(packages: Set<String>) {
        prefs.edit()
            .putStringSet(KEY_PROTECTED_PACKAGES, LinkedHashSet(packages))
            .apply()
    }

    fun isProtected(packageName: String): Boolean = protectedPackages.contains(packageName)

    fun setUnlockedPackage(packageName: String?) {
        val editor = prefs.edit()
        if (packageName.isNullOrBlank()) {
            editor.remove(KEY_UNLOCKED_PACKAGE)
        } else {
            editor.putString(KEY_UNLOCKED_PACKAGE, packageName)
        }
        editor.apply()
    }

    fun recordUnlock(packageName: String) {
        prefs.edit()
            .putString(KEY_UNLOCKED_PACKAGE, packageName)
            .putString(KEY_LAST_UNLOCK_PACKAGE, packageName)
            .putLong(KEY_LAST_UNLOCK_AT, SystemClock.elapsedRealtime())
            .apply()
    }

    fun clearUnlockHistory() {
        prefs.edit()
            .remove(KEY_LAST_UNLOCK_PACKAGE)
            .remove(KEY_LAST_UNLOCK_AT)
            .apply()
    }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hash(salt: String, value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$value".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (index in a.indices) diff = diff or (a[index].code xor b[index].code)
        return diff == 0
    }

    companion object {
        const val MODE_PIN = "pin"
        const val MODE_PATTERN = "pattern"
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8
        const val UNLOCK_GRACE_MS = 1500L

        private const val PATTERN_MIN_POINTS = 4
        private const val DEFAULT_PIN_LENGTH = 4
        private const val PREFS_NAME = "mini_app_lock_prefs"
        private const val KEY_INITIALIZED = "initialized"
        private const val KEY_PROTECTED_PACKAGES = "protected_packages"
        private const val KEY_UNLOCKED_PACKAGE = "unlocked_package"
        private const val KEY_LAST_UNLOCK_PACKAGE = "last_unlock_package"
        private const val KEY_LAST_UNLOCK_AT = "last_unlock_at"
        private const val KEY_LOCK_MODE = "lock_mode"
        private const val KEY_PIN_LENGTH = "pin_length"
        private const val KEY_SHUFFLE_DIGITS = "shuffle_digits"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PATTERN_HASH = "pattern_hash"
        private const val KEY_PATTERN_SALT = "pattern_salt"
        private const val KEY_PIN_LEGACY = "pin"
        private const val DEFAULT_PROTECTED_PACKAGE = "com.instagram.android"
    }
}
