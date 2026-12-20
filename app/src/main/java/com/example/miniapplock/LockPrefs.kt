package com.example.miniapplock

import android.content.Context
import android.os.SystemClock

class LockPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        if (!prefs.contains(KEY_INITIALIZED)) {
            prefs.edit()
                .putStringSet(KEY_PROTECTED_PACKAGES, setOf(DEFAULT_PROTECTED_PACKAGE))
                .putBoolean(KEY_INITIALIZED, true)
                .apply()
        }
    }

    val pin: String?
        get() = prefs.getString(KEY_PIN, null)?.takeIf { it.isNotBlank() }

    val unlockedPackage: String?
        get() = prefs.getString(KEY_UNLOCKED_PACKAGE, null)?.takeIf { it.isNotBlank() }

    val lastUnlockedPackage: String?
        get() = prefs.getString(KEY_LAST_UNLOCK_PACKAGE, null)?.takeIf { it.isNotBlank() }

    val lastUnlockAt: Long
        get() = prefs.getLong(KEY_LAST_UNLOCK_AT, 0L)

    val protectedPackages: Set<String>
        get() = prefs.getStringSet(KEY_PROTECTED_PACKAGES, null)?.toSet() ?: emptySet()

    fun setPin(value: String?) {
        val editor = prefs.edit()
        if (value.isNullOrBlank()) {
            editor.remove(KEY_PIN)
        } else {
            editor.putString(KEY_PIN, value)
        }
        editor.apply()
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

    companion object {
        const val UNLOCK_GRACE_MS = 1500L

        private const val PREFS_NAME = "mini_app_lock_prefs"
        private const val KEY_INITIALIZED = "initialized"
        private const val KEY_PIN = "pin"
        private const val KEY_PROTECTED_PACKAGES = "protected_packages"
        private const val KEY_UNLOCKED_PACKAGE = "unlocked_package"
        private const val KEY_LAST_UNLOCK_PACKAGE = "last_unlock_package"
        private const val KEY_LAST_UNLOCK_AT = "last_unlock_at"
        private const val DEFAULT_PROTECTED_PACKAGE = "com.instagram.android"
    }
}
