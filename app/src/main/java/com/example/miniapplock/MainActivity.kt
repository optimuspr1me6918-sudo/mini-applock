package com.example.miniapplock

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: LockPrefs
    private lateinit var pinInput: EditText
    private lateinit var launcherListView: ListView
    private var packageByPosition: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LockPrefs(this)
        setContentView(R.layout.activity_main)

        pinInput = findViewById(R.id.pin_input)
        findViewById<Button>(R.id.save_pin_button).setOnClickListener { savePin() }
        findViewById<Button>(R.id.accessibility_button).setOnClickListener { openAccessibilitySettings() }

        launcherListView = findViewById(R.id.launcher_list)
        launcherListView.choiceMode = ListView.CHOICE_MODE_MULTIPLE

        val apps = loadLaunchableApps()
        packageByPosition = apps.map { it.first }
        launcherListView.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            apps.map { it.second },
        )

        val protectedPackages = prefs.protectedPackages
        packageByPosition.forEachIndexed { index, packageName ->
            launcherListView.setItemChecked(index, packageName in protectedPackages)
        }
        launcherListView.setOnItemClickListener { _, _, _, _ -> saveSelection() }
    }

    private fun savePin() {
        val pin = pinInput.text?.toString().orEmpty()
        if (pin.length != PIN_LENGTH || !pin.all { it in '0'..'9' }) {
            pinInput.error = getString(R.string.pin_error)
            return
        }
        prefs.setPin(pin)
        Toast.makeText(this, R.string.pin_saved, Toast.LENGTH_SHORT).show()
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.accessibility_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
        val packageManager = packageManager
        val apps = LinkedHashMap<String, String>()
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        )

        for (intent in intents) {
            for (resolveInfo in packageManager.queryIntentActivities(intent, 0)) {
                val packageName = resolveInfo.activityInfo?.packageName ?: continue
                if (packageName == this.packageName) continue
                val label = resolveInfo.loadLabel(packageManager).toString().ifBlank { packageName }
                if (!apps.containsKey(packageName)) {
                    apps[packageName] = label
                }
            }
        }

        return apps.map { entry -> entry.key to entry.value }
    }

    private fun saveSelection() {
        if (!::launcherListView.isInitialized) return

        val checked = HashSet<String>()
        packageByPosition.forEachIndexed { index, packageName ->
            if (launcherListView.isItemChecked(index)) {
                checked.add(packageName)
            }
        }

        // Packages that are not shown in the list (for example a not-yet-installed
        // Instagram) must not be silently removed.
        checked.addAll(prefs.protectedPackages.filterNot { it in packageByPosition })
        prefs.setProtectedPackages(checked)
    }

    override fun onStop() {
        super.onStop()
        saveSelection()
    }

    companion object {
        private const val PIN_LENGTH = 4
    }
}
