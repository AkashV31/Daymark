package com.daymark.companion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var modelModeGroup: RadioGroup
    private lateinit var baseUrlField: EditText
    private lateinit var modelField: EditText
    private lateinit var apiKeyField: EditText
    private lateinit var daymarkTokenField: EditText
    private lateinit var apiKeyLabel: TextView
    private lateinit var statusText: TextView
    private lateinit var backgroundExecutor: ExecutorService
    private var startOverlayPending = false
    private var notificationPermissionRequested = false
    private var overlayPermissionRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backgroundExecutor = Executors.newSingleThreadExecutor()
        buildSettingsScreen()
        if (intent?.action == ACTION_START_ASSISTANT) startOverlayPending = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_START_ASSISTANT) {
            startOverlayPending = true
            overlayPermissionRequested = false
            startOverlayWhenReady()
        }
    }

    override fun onResume() {
        super.onResume()
        if (startOverlayPending) startOverlayWhenReady()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            notificationPermissionRequested = true
            openOverlayPermissionOrStart()
        }
    }

    override fun onDestroy() {
        if (::backgroundExecutor.isInitialized) backgroundExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildSettingsScreen() {
        var preferencesError: String? = null
        val saved = try {
            CompanionPreferences.read(this)
        } catch (error: Exception) {
            preferencesError = error.message ?: "Saved credentials could not be read."
            CompanionConfig()
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(30))
            setBackgroundColor(Color.rgb(247, 247, 252))
        }
        val scrollView = ScrollView(this).apply {
            addView(content)
        }
        setContentView(scrollView)

        content.addView(
            TextView(this).apply {
                text = getString(R.string.companion_title)
                textSize = 26f
                setTextColor(Color.rgb(28, 29, 48))
            },
            matchWrap()
        )
        content.addView(
            TextView(this).apply {
                text = getString(R.string.companion_intro)
                textSize = 15f
                setTextColor(Color.rgb(85, 88, 110))
            },
            spaced()
        )

        content.addView(sectionTitle(getString(R.string.model_section)))
        modelModeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val localMode = RadioButton(this).apply {
            id = ID_LOCAL_MODE
            text = getString(R.string.model_local)
        }
        val apiMode = RadioButton(this).apply {
            id = ID_API_MODE
            text = getString(R.string.model_api_key)
        }
        modelModeGroup.addView(localMode)
        modelModeGroup.addView(apiMode)
        modelModeGroup.check(if (saved.mode == ModelMode.LOCAL) ID_LOCAL_MODE else ID_API_MODE)
        content.addView(modelModeGroup, spaced())

        baseUrlField = editField(
            getString(R.string.model_url_hint),
            saved.baseUrl
        )
        content.addView(baseUrlField, spaced())
        modelField = editField(getString(R.string.model_id_hint), saved.modelName)
        content.addView(modelField, spaced())

        apiKeyLabel = sectionDescription(getString(R.string.api_key_description))
        apiKeyField = editField(getString(R.string.api_key_hint), saved.apiKey, password = true)
        content.addView(apiKeyLabel, spaced())
        content.addView(apiKeyField, smallSpacing())
        modelModeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == ID_LOCAL_MODE) ModelMode.LOCAL else ModelMode.API
            apiKeyLabel.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
            apiKeyField.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
            val currentUrl = baseUrlField.text.toString().trim()
            if (
                mode == ModelMode.LOCAL &&
                (currentUrl.isBlank() || currentUrl == CompanionConfig.DEFAULT_API_URL)
            ) {
                baseUrlField.setText(CompanionConfig.DEFAULT_LOCAL_URL)
            } else if (
                mode == ModelMode.API &&
                (currentUrl.isBlank() || currentUrl == CompanionConfig.DEFAULT_LOCAL_URL)
            ) {
                baseUrlField.setText(CompanionConfig.DEFAULT_API_URL)
            }
        }
        val remoteWarning = sectionDescription(
            getString(R.string.hosted_api_privacy)
        )
        content.addView(remoteWarning, spaced())

        content.addView(sectionTitle(getString(R.string.connect_daymark_section)))
        content.addView(
            sectionDescription(getString(R.string.connect_daymark_instructions)),
            spaced()
        )
        daymarkTokenField = editField(getString(R.string.daymark_token_hint), saved.daymarkToken, password = true)
        content.addView(daymarkTokenField, smallSpacing())

        statusText = sectionDescription("")
        content.addView(statusText, spaced())
        preferencesError?.let(::showStatus)

        content.addView(
            actionButton(getString(R.string.save_settings)) { saveConfiguration()?.let { showStatus(getString(R.string.settings_saved)) } },
            spaced()
        )
        content.addView(
            actionButton(getString(R.string.test_model_connection)) { testModelConnection() },
            smallSpacing()
        )
        content.addView(
            actionButton(getString(R.string.test_daymark_connection)) { testDaymarkConnection() },
            smallSpacing()
        )
        content.addView(
            actionButton(getString(R.string.start_floating_assistant)) {
                val config = saveConfiguration() ?: return@actionButton
                if (config.daymarkToken.isBlank()) {
                    showStatus(getString(R.string.daymark_token_required))
                    return@actionButton
                }
                startOverlayPending = true
                overlayPermissionRequested = false
                startOverlayWhenReady()
            },
            spaced()
        )
        content.addView(
            actionButton(getString(R.string.stop_floating_assistant)) {
                stopService(Intent(this, FloatingAssistantService::class.java))
                showStatus(getString(R.string.floating_assistant_stopped))
            },
            smallSpacing()
        )
        content.addView(
            sectionDescription(getString(R.string.shortcut_help)),
            spaced()
        )
        updateModeFields(saved.mode)
    }

    private fun saveConfiguration(): CompanionConfig? {
        val mode = if (modelModeGroup.checkedRadioButtonId == ID_LOCAL_MODE) {
            ModelMode.LOCAL
        } else {
            ModelMode.API
        }
        val config = CompanionConfig(
            mode = mode,
            baseUrl = baseUrlField.text.toString().trim(),
            modelName = modelField.text.toString().trim(),
            apiKey = apiKeyField.text.toString(),
            daymarkToken = daymarkTokenField.text.toString().trim()
        )
        if (!CompanionPreferences.isAllowedModelUrl(config.mode, config.baseUrl)) {
            showStatus(
                getString(
                    if (mode == ModelMode.LOCAL) {
                        R.string.local_url_must_be_loopback
                    } else {
                        R.string.api_url_must_be_https_or_loopback
                    }
                )
            )
            return null
        }
        if (config.modelName.isBlank()) {
            showStatus(getString(R.string.model_id_required))
            return null
        }
        if (config.mode == ModelMode.API && config.apiKey.isBlank()) {
            showStatus(getString(R.string.api_key_required))
            return null
        }
        return try {
            CompanionPreferences.save(this, config)
            showStatus(getString(R.string.settings_saved))
            config
        } catch (error: Exception) {
            showStatus(error.message ?: "Could not securely save the settings.")
            null
        }
    }

    private fun testModelConnection() {
        val config = saveConfiguration() ?: return
        showStatus(getString(R.string.model_connection_testing))
        backgroundExecutor.execute {
            val result = runCatching {
                CompanionLlmClient(config) {
                    DaymarkBridgeClient(this, config.daymarkToken)
                }.testModel()
            }
            runOnUiThread {
                result.onSuccess(::showStatus)
                    .onFailure { error -> showStatus(error.message ?: "Could not reach the model server.") }
            }
        }
    }

    private fun testDaymarkConnection() {
        val config = saveConfiguration() ?: return
        if (config.daymarkToken.isBlank()) {
            showStatus(getString(R.string.daymark_token_required))
            return
        }
        showStatus(getString(R.string.daymark_connection_testing))
        backgroundExecutor.execute {
            val result = runCatching {
                DaymarkBridgeClient(this, config.daymarkToken).listTools()
            }
            runOnUiThread {
                result.onSuccess { tools ->
                    showStatus(
                        resources.getQuantityString(
                            R.plurals.daymark_tools_connected,
                            tools.size,
                            tools.size,
                            tools.joinToString { it.name }
                        )
                    )
                }.onFailure { error ->
                    showStatus(error.message ?: "Could not connect to Daymark.")
                }
            }
        }
    }

    private fun startOverlayWhenReady() {
        if (!startOverlayPending) return
        val config = try {
            CompanionPreferences.read(this)
        } catch (error: Exception) {
            startOverlayPending = false
            showStatus(error.message ?: "Saved credentials could not be read.")
            return
        }
        if (config.daymarkToken.isBlank()) {
            startOverlayPending = false
            showStatus(getString(R.string.daymark_token_required))
            return
        }
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !notificationPermissionRequested
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        openOverlayPermissionOrStart()
    }

    private fun openOverlayPermissionOrStart() {
        if (!Settings.canDrawOverlays(this)) {
            if (overlayPermissionRequested) {
                showStatus(getString(R.string.overlay_permission_required))
                return
            }
            overlayPermissionRequested = true
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(permissionIntent)
            return
        }
        startOverlayPending = false
        startForegroundService(Intent(this, FloatingAssistantService::class.java).apply {
            action = FloatingAssistantService.ACTION_SHOW
        })
        finish()
    }

    private fun updateModeFields(mode: ModelMode) {
        apiKeyLabel.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
        apiKeyField.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
    }

    private fun editField(hintText: String, value: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            setText(value)
            textSize = 16f
            if (password) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            layoutParams = matchWrap()
        }

    private fun sectionTitle(value: String): TextView =
        TextView(this).apply {
            text = value
            textSize = 19f
            setTextColor(Color.rgb(47, 49, 78))
            setPadding(0, dp(18), 0, dp(4))
        }

    private fun sectionDescription(value: String): TextView =
        TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(Color.rgb(85, 88, 110))
        }

    private fun actionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            setOnClickListener { action() }
            layoutParams = matchWrap()
        }

    private fun showStatus(value: String) {
        if (::statusText.isInitialized) statusText.text = value
    }

    private fun matchWrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun spaced(): LinearLayout.LayoutParams = matchWrap().apply {
        topMargin = dp(12)
    }

    private fun smallSpacing(): LinearLayout.LayoutParams = matchWrap().apply {
        topMargin = dp(4)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_START_ASSISTANT = "com.daymark.companion.action.START_ASSISTANT"
        private const val REQUEST_NOTIFICATIONS = 3001
        private const val ID_LOCAL_MODE = 1101
        private const val ID_API_MODE = 1102
    }
}
