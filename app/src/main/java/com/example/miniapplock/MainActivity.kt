package com.example.miniapplock

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ListView
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: LockPrefs
    private lateinit var launcherListView: ListView
    private lateinit var appSearch: EditText
    private lateinit var appAdapter: ArrayAdapter<String>
    private lateinit var modeGroup: RadioGroup
    private lateinit var pinLengthSpinner: Spinner
    private lateinit var shuffleCheckbox: CheckBox
    private lateinit var biometricCheckbox: CheckBox
    private lateinit var pinDots: PinDotsView
    private lateinit var pinKeypad: GridLayout
    private lateinit var patternView: PatternLockView
    private lateinit var pinLengthRow: View
    private lateinit var setupMessage: TextView
    private lateinit var serviceStatusText: TextView
    private lateinit var digitButtons: List<Button>

    private var allApps: List<Pair<String, String>> = emptyList()
    private var visibleApps: List<Pair<String, String>> = emptyList()
    private var packageByPosition: List<String> = emptyList()
    private val enteredPin = StringBuilder()
    private var pendingPattern: List<Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LockPrefs(this)
        setContentView(R.layout.activity_main)

        bindViews()
        setupModeControls()
        setupPinLength()
        setupShuffle()
        setupBiometric()
        setupKeypad()
        setupPatternView()
        setupAppSearch()

        findViewById<Button>(R.id.accessibility_button).setOnClickListener {
            openAccessibilitySettings()
        }
        findViewById<Button>(R.id.save_pin_button).setOnClickListener { saveCredential() }

        loadApps()
        applyModeUi()
    }

    override fun onResume() {
        super.onResume()
        refreshServiceStatus()
    }

    private fun bindViews() {
        launcherListView = findViewById(R.id.launcher_list)
        appSearch = findViewById(R.id.app_search)
        modeGroup = findViewById(R.id.mode_group)
        pinLengthSpinner = findViewById(R.id.pin_length_spinner)
        shuffleCheckbox = findViewById(R.id.shuffle_checkbox)
        biometricCheckbox = findViewById(R.id.biometric_checkbox)
        pinDots = findViewById(R.id.pin_dots)
        pinKeypad = findViewById(R.id.pin_keypad)
        patternView = findViewById(R.id.pattern_view)
        pinLengthRow = findViewById(R.id.pin_length_row)
        setupMessage = findViewById(R.id.setup_message)
        serviceStatusText = findViewById(R.id.service_status_text)

        digitButtons = listOf(
            R.id.key_0, R.id.key_1, R.id.key_2, R.id.key_3, R.id.key_4,
            R.id.key_5, R.id.key_6, R.id.key_7, R.id.key_8, R.id.key_9,
        ).map { findViewById<Button>(it) }
    }

    private fun setupModeControls() {
        modeGroup.check(if (prefs.lockMode == LockPrefs.MODE_PATTERN) R.id.mode_pattern else R.id.mode_pin)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.setLockMode(if (checkedId == R.id.mode_pattern) LockPrefs.MODE_PATTERN else LockPrefs.MODE_PIN)
            resetCredentialInput()
            applyModeUi()
        }
    }

    private fun setupPinLength() {
        val lengths = (LockPrefs.MIN_PIN_LENGTH..LockPrefs.MAX_PIN_LENGTH).map { it.toString() }
        pinLengthSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            lengths,
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        pinLengthSpinner.setSelection((prefs.pinLength - LockPrefs.MIN_PIN_LENGTH).coerceAtLeast(0))
        pinLengthSpinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            prefs.setPinLength(position + LockPrefs.MIN_PIN_LENGTH)
            enteredPin.setLength(0)
            refreshDots()
        }
    }

    private fun setupShuffle() {
        shuffleCheckbox.isChecked = prefs.shuffleDigits
        shuffleCheckbox.setOnCheckedChangeListener { _, checked ->
            prefs.setShuffleDigits(checked)
            refreshKeypad()
        }
    }

    private fun setupBiometric() {
        biometricCheckbox.isChecked = prefs.biometricEnabled
        biometricCheckbox.setOnCheckedChangeListener { _, checked ->
            prefs.setBiometricEnabled(checked)
        }
    }

    private fun setupKeypad() {
        digitButtons.forEach { button ->
            button.setOnClickListener { onDigit(button.text.toString()) }
        }
        findViewById<Button>(R.id.key_backspace).setOnClickListener {
            if (enteredPin.isNotEmpty()) {
                enteredPin.deleteCharAt(enteredPin.length - 1)
                refreshDots()
            }
        }
        findViewById<Button>(R.id.key_reset).setOnClickListener { resetCredentialInput() }
    }

    private fun setupPatternView() {
        patternView.setOnPatternListener(object : PatternLockView.OnPatternListener {
            override fun onPatternStarted() = Unit

            override fun onPatternChanged(pattern: List<Int>) = Unit

            override fun onPatternComplete(pattern: List<Int>) {
                val first = pendingPattern
                if (first == null) {
                    pendingPattern = pattern
                    setupMessage.setText(R.string.pattern_repeat)
                } else if (first == pattern) {
                    prefs.savePattern(pattern)
                    pendingPattern = null
                    patternView.clear()
                    setupMessage.setText(R.string.pattern_saved)
                    Toast.makeText(this@MainActivity, R.string.pattern_saved, Toast.LENGTH_SHORT).show()
                } else {
                    pendingPattern = null
                    patternView.clear()
                    setupMessage.setText(R.string.pattern_mismatch)
                }
            }

            override fun onPatternTooShort(pointCount: Int) {
                setupMessage.setText(R.string.pattern_too_short)
            }
        })
    }

    private fun setupAppSearch() {
        appSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })
        findViewById<Button>(R.id.clear_search_button).setOnClickListener {
            appSearch.setText("")
            appSearch.clearFocus()
            applyFilter("")
        }
    }

    private fun onDigit(digit: String) {
        if (enteredPin.length >= prefs.pinLength) return
        enteredPin.append(digit)
        refreshDots()
    }

    private fun refreshDots() {
        pinDots.configure(prefs.pinLength, enteredPin.length)
    }

    private fun refreshKeypad() {
        val digits = (0..9).map { it.toString() }.toMutableList()
        if (prefs.shuffleDigits) digits.shuffle()
        digitButtons.forEachIndexed { index, button ->
            button.text = digits[index]
        }
    }

    private fun resetCredentialInput() {
        enteredPin.setLength(0)
        pendingPattern = null
        if (::pinDots.isInitialized) refreshDots()
        if (::patternView.isInitialized) patternView.clear()
        if (::setupMessage.isInitialized) setupMessage.text = ""
    }

    private fun applyModeUi() {
        val patternMode = prefs.lockMode == LockPrefs.MODE_PATTERN
        pinLengthRow.visibility = if (patternMode) View.GONE else View.VISIBLE
        pinDots.visibility = if (patternMode) View.GONE else View.VISIBLE
        pinKeypad.visibility = if (patternMode) View.GONE else View.VISIBLE
        patternView.visibility = if (patternMode) View.VISIBLE else View.GONE
        shuffleCheckbox.isEnabled = !patternMode
        refreshDots()
        refreshKeypad()
    }

    private fun saveCredential() {
        if (prefs.lockMode == LockPrefs.MODE_PATTERN) {
            if (!prefs.hasPattern) {
                setupMessage.setText(R.string.pattern_not_saved)
                return
            }
            Toast.makeText(this, R.string.pattern_saved, Toast.LENGTH_SHORT).show()
        } else {
            if (enteredPin.length != prefs.pinLength) {
                setupMessage.text = getString(R.string.pin_error, prefs.pinLength)
                return
            }
            prefs.savePin(enteredPin.toString(), prefs.pinLength)
            enteredPin.setLength(0)
            refreshDots()
            Toast.makeText(this, R.string.pin_saved, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.accessibility_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshServiceStatus() {
        val enabled = isAccessibilityServiceEnabled()
        serviceStatusText.text = getString(
            if (enabled) R.string.service_status_enabled else R.string.service_status_disabled,
        )
        serviceStatusText.setTextColor(
            getColor(if (enabled) R.color.success else R.color.error),
        )
    }

    @Suppress("DEPRECATION")
    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        val expected = ComponentName(this, LockAccessibilityService::class.java)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component == expected) return true
        }
        return false
    }

    private fun loadApps() {
        launcherListView.choiceMode = ListView.CHOICE_MODE_MULTIPLE
        allApps = loadLaunchableApps()
        appAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            mutableListOf<String>(),
        )
        launcherListView.adapter = appAdapter
        applyFilter("")
        launcherListView.setOnItemClickListener { _, _, _, _ -> saveSelection() }
    }

    private fun applyFilter(query: String) {
        if (!::appAdapter.isInitialized) return
        val needle = query.trim().lowercase()
        visibleApps = if (needle.isEmpty()) {
            allApps
        } else {
            allApps.filter { (packageName, label) ->
                label.lowercase().contains(needle) || packageName.lowercase().contains(needle)
            }
        }
        packageByPosition = visibleApps.map { it.first }

        appAdapter.clear()
        appAdapter.addAll(visibleApps.map { it.second })
        appAdapter.notifyDataSetChanged()

        val protectedPackages = prefs.protectedPackages
        packageByPosition.forEachIndexed { index, packageName ->
            launcherListView.setItemChecked(index, packageName in protectedPackages)
        }
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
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
        // Hidden/filtered-out packages must keep their previous state.
        checked.addAll(prefs.protectedPackages.filterNot { it in packageByPosition })
        prefs.setProtectedPackages(checked)
    }

    override fun onStop() {
        super.onStop()
        saveSelection()
    }

    private class SimpleItemSelectedListener(
        private val onSelected: (Int) -> Unit,
    ) : android.widget.AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
            onSelected(position)
        }

        override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
    }
}
