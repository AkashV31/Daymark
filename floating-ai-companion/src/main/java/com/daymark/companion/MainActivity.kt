package com.daymark.companion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var palette: CompanionPalette
    private lateinit var fonts: CompanionTypefaces
    private var selectedMode: ModelMode = ModelMode.API
    private lateinit var localModeButton: TextView
    private lateinit var apiModeButton: TextView
    private lateinit var baseUrlField: EditText
    private lateinit var modelField: EditText
    private lateinit var apiKeyField: EditText
    private lateinit var daymarkTokenField: EditText
    private lateinit var apiKeyLabel: TextView
    private lateinit var compactToolsRow: View
    private lateinit var localHelpText: TextView
    private lateinit var hostedPrivacyText: TextView
    private var compactLocalTools = true
    private var strictSecurity = true
    private lateinit var customAuthorityLabel: TextView
    private lateinit var customAuthorityField: EditText
    private lateinit var relaxedWarningText: TextView
    private lateinit var statusCard: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var backgroundExecutor: ExecutorService
    private var startOverlayPending = false
    private var notificationPermissionRequested = false
    private var permissionRequestInFlight = false
    private var overlayPermissionRequested = false
    private var overlaySettingsInFlight = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = CompanionPalette.forContext(this)
        fonts = CompanionTypefaces.forContext(this)
        backgroundExecutor = Executors.newSingleThreadExecutor()
        buildSettingsScreen()
        configureSystemBars()
        if (intent?.action == ACTION_START_ASSISTANT) startOverlayPending = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_START_ASSISTANT) {
            startOverlayPending = true
            notificationPermissionRequested = false
            permissionRequestInFlight = false
            overlayPermissionRequested = false
            overlaySettingsInFlight = false
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDaymarkAppearance()
        if (startOverlayPending && !permissionRequestInFlight && !overlaySettingsInFlight) {
            startOverlayWhenReady()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            permissionRequestInFlight = false
            notificationPermissionRequested = true
            if (startOverlayPending) {
                openOverlayPermissionOrStart()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            overlaySettingsInFlight = false
            if (!startOverlayPending) return
            if (Settings.canDrawOverlays(this)) {
                openOverlayPermissionOrStart()
            } else {
                window?.decorView?.postDelayed({
                    if (!isFinishing && !isDestroyed && startOverlayPending) {
                        if (Settings.canDrawOverlays(this)) {
                            openOverlayPermissionOrStart()
                        } else {
                            startOverlayPending = false
                            showStatus(getString(R.string.overlay_permission_required))
                        }
                    }
                }, OVERLAY_RECHECK_DELAY_MILLIS)
            }
        }
    }

    override fun onDestroy() {
        if (::backgroundExecutor.isInitialized) backgroundExecutor.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun configureSystemBars() {
        val currentWindow = window ?: return
        currentWindow.statusBarColor = palette.canvas
        currentWindow.navigationBarColor = palette.canvas
        val decor = currentWindow.decorView
        decor.post {
            if (isFinishing || isDestroyed) return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                currentWindow.insetsController?.setSystemBarsAppearance(
                    if (palette.isDark) 0 else mask,
                    mask
                )
            } else {
                val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                decor.systemUiVisibility = if (palette.isDark) {
                    decor.systemUiVisibility and flags.inv()
                } else {
                    decor.systemUiVisibility or flags
                }
            }
        }
    }

    private fun buildSettingsScreen() {
        var preferencesError: String? = null
        val saved = try {
            CompanionPreferences.read(this)
        } catch (error: Exception) {
            preferencesError = error.message ?: "Saved credentials could not be read."
            CompanionConfig()
        }
        selectedMode = saved.mode
        val activeStyle = CompanionStyleStore.read(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
            setBackgroundColor(palette.canvas)
        }
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(palette.canvas)
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(
                        insets.systemWindowInsetLeft,
                        insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight,
                        insets.systemWindowInsetBottom
                    )
                }
                insets
            }
            addView(content)
        }
        setContentView(scrollView)

        content.addView(eyebrowLabel("DAYMARK · COMPANION"))
        content.addView(
            TextView(this).apply {
                text = getString(R.string.companion_title)
                textSize = 28f
                typeface = fonts.display
                setTextColor(palette.ink)
                setPadding(0, dp(4), 0, dp(4))
            },
            matchWrap()
        )
        content.addView(
            TextView(this).apply {
                text = getString(R.string.companion_intro)
                textSize = 13.5f
                typeface = fonts.regular
                setLineSpacing(dp(3).toFloat(), 1f)
                setTextColor(palette.mutedInk)
            },
            matchWrap()
        )
        content.addView(hairlineDivider(), topSpace(16))

        // Status banner (hidden until populated)
        statusText = TextView(this).apply {
            textSize = 13.5f
            typeface = fonts.medium
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(palette.ink)
        }
        statusCard = paperCard().apply {
            background = palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(14)).toFloat(), dp(1))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            visibility = View.GONE
            addView(statusText, matchWrap())
        }
        content.addView(statusCard, topSpace(14))

        // Appearance card
        val appearanceCard = paperCard()
        appearanceCard.addView(eyebrowLabel(getString(R.string.appearance_section).uppercase()))
        val matching = activeStyle == CompanionThemeStyle.MATCH_DAYMARK
        appearanceCard.addView(
            switchRow(
                title = getString(R.string.match_daymark_title),
                description = getString(
                    if (matching && DaymarkAppearanceStore.read(this) == null) R.string.match_daymark_waiting
                    else R.string.match_daymark_description
                ),
                checked = matching
            ) { checked ->
                applyStyle(if (checked) CompanionThemeStyle.MATCH_DAYMARK else CompanionThemeStyle.AUTO_PAPER)
            },
            topSpace(10)
        )
        if (!matching) {
            val styleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            CompanionThemeStyle.entries.filter { it != CompanionThemeStyle.MATCH_DAYMARK }.forEach { option ->
                val selected = option == activeStyle
                val tab = TextView(this).apply {
                    text = option.label
                    textSize = 12f
                    typeface = if (selected) fonts.semiBold else fonts.regular
                    setTextColor(if (selected) palette.primary else palette.mutedInk)
                    gravity = Gravity.CENTER
                    minHeight = dp(34)
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    if (selected) {
                        background = palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(8)).toFloat(), dp(1))
                    }
                    setOnClickListener { applyStyle(option) }
                }
                styleRow.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            appearanceCard.addView(styleRow, topSpace(10))
        }
        content.addView(appearanceCard, topSpace(14))

        // Overlay behaviour card
        val overlayCard = paperCard()
        overlayCard.addView(eyebrowLabel(getString(R.string.idle_style_section).uppercase()))
        overlayCard.addView(
            optionRow(
                listOf(IdleStyle.BUBBLE to getString(R.string.idle_style_bubble), IdleStyle.EDGE to getString(R.string.idle_style_edge)),
                current = { OverlayPreferences.read(this).idleStyle },
                onSelect = { choice -> OverlayPreferences.update(this) { it.copy(idleStyle = choice) } }
            ),
            topSpace(10)
        )
        overlayCard.addView(
            optionRow(
                listOf(EdgeSide.LEFT to getString(R.string.edge_side_left), EdgeSide.RIGHT to getString(R.string.edge_side_right)),
                current = { OverlayPreferences.read(this).side },
                onSelect = { choice -> OverlayPreferences.update(this) { it.copy(side = choice) } }
            ),
            topSpace(8)
        )
        val startMinimizedRow = switchRow(
            title = getString(R.string.start_minimized),
            description = getString(R.string.start_minimized_description),
            checked = OverlayPreferences.read(this).startMinimized
        ) { checked -> OverlayPreferences.update(this@MainActivity) { it.copy(startMinimized = checked) } }
        overlayCard.addView(startMinimizedRow, topSpace(12))
        content.addView(overlayCard, topSpace(14))

        // Model connection card
        val modelCard = paperCard()
        modelCard.addView(eyebrowLabel(getString(R.string.model_section).uppercase()))

        val modeTray = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        localModeButton = segmentedTab(getString(R.string.model_local)) { switchMode(ModelMode.LOCAL) }
        apiModeButton = segmentedTab(getString(R.string.model_api_key)) { switchMode(ModelMode.API) }
        modeTray.addView(localModeButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modeTray.addView(apiModeButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modelCard.addView(modeTray, topSpace(10))

        modelCard.addView(fieldLabel(getString(R.string.endpoint_url_label)), topSpace(12))
        baseUrlField = editField(getString(R.string.model_url_hint), saved.baseUrl)
        modelCard.addView(baseUrlField, topSpace(4))

        modelCard.addView(fieldLabel(getString(R.string.model_id_label)), topSpace(10))
        modelField = editField(getString(R.string.model_id_hint), saved.modelName)
        modelCard.addView(modelField, topSpace(4))

        apiKeyLabel = fieldLabel(getString(R.string.api_key_description))
        apiKeyField = editField(getString(R.string.api_key_hint), saved.apiKey, password = true)
        modelCard.addView(apiKeyLabel, topSpace(10))
        modelCard.addView(apiKeyField, topSpace(4))

        compactToolsRow = switchRow(
            title = getString(R.string.compact_tools_title),
            description = getString(R.string.compact_tools_description),
            checked = saved.compactLocalTools
        ) { checked -> compactLocalTools = checked }
        compactLocalTools = saved.compactLocalTools
        modelCard.addView(compactToolsRow, topSpace(14))
        localHelpText = sectionDescription(getString(R.string.local_model_help)).apply {
            textSize = 12f
            setTextIsSelectable(true)
        }
        modelCard.addView(localHelpText, topSpace(10))
        hostedPrivacyText = sectionDescription(getString(R.string.hosted_api_privacy)).apply {
            textSize = 12f
        }
        modelCard.addView(hostedPrivacyText, topSpace(12))
        content.addView(modelCard, topSpace(14))

        // Daymark bridge card
        val bridgeCard = paperCard()
        bridgeCard.addView(eyebrowLabel(getString(R.string.connect_daymark_section).uppercase()))
        bridgeCard.addView(
            sectionDescription(getString(R.string.connect_daymark_instructions)),
            topSpace(6)
        )
        bridgeCard.addView(fieldLabel(getString(R.string.bearer_token_label)), topSpace(10))
        daymarkTokenField = editField(getString(R.string.daymark_token_hint), saved.daymarkToken, password = true)
        bridgeCard.addView(daymarkTokenField, topSpace(4))
        content.addView(bridgeCard, topSpace(14))

        // Security card
        val securityCard = paperCard()
        securityCard.addView(eyebrowLabel(getString(R.string.security_section).uppercase()))
        securityCard.addView(sectionDescription(getString(R.string.security_always_on)).apply { textSize = 12f }, topSpace(6))
        strictSecurity = saved.strictSecurity
        securityCard.addView(
            switchRow(
                title = getString(R.string.strict_security_title),
                description = getString(R.string.strict_security_description),
                checked = saved.strictSecurity
            ) { checked ->
                strictSecurity = checked
                updateSecurityFields()
            },
            topSpace(12)
        )
        relaxedWarningText = sectionDescription(getString(R.string.strict_security_off_warning)).apply {
            textSize = 12f
            setTextColor(palette.toolErrorInk)
        }
        securityCard.addView(relaxedWarningText, topSpace(10))
        customAuthorityLabel = fieldLabel(getString(R.string.custom_authority_label))
        securityCard.addView(customAuthorityLabel, topSpace(10))
        customAuthorityField = editField(getString(R.string.custom_authority_hint), saved.customProviderAuthority)
        securityCard.addView(customAuthorityField, topSpace(4))
        content.addView(securityCard, topSpace(14))
        updateSecurityFields()

        // Primary CTA + balanced secondary actions + low-emphasis diagnostics
        content.addView(
            primaryButton(getString(R.string.start_floating_assistant)) {
                val config = saveConfiguration() ?: return@primaryButton
                if (config.daymarkToken.isBlank()) {
                    showStatus(getString(R.string.daymark_token_required))
                    return@primaryButton
                }
                startOverlayPending = true
                notificationPermissionRequested = false
                permissionRequestInFlight = false
                overlayPermissionRequested = false
                overlaySettingsInFlight = false
                startOverlayWhenReady()
            },
            topSpace(18)
        )

        val saveStopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        saveStopRow.addView(
            secondaryButton(getString(R.string.save_settings)) { saveConfiguration() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) }
        )
        saveStopRow.addView(
            secondaryButton(getString(R.string.stop_floating_assistant)) {
                startOverlayPending = false
                stopService(Intent(this, FloatingAssistantService::class.java))
                showStatus(getString(R.string.floating_assistant_stopped))
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(5) }
        )
        content.addView(saveStopRow, topSpace(10))

        val diagnosticsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        diagnosticsRow.addView(
            textAction(getString(R.string.test_model_connection)) { testModelConnection() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) }
        )
        diagnosticsRow.addView(
            textAction(getString(R.string.test_daymark_connection)) { testDaymarkConnection() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) }
        )
        content.addView(diagnosticsRow, topSpace(10))

        content.addView(
            sectionDescription(getString(R.string.shortcut_help)).apply {
                textSize = 12f
                gravity = Gravity.CENTER_HORIZONTAL
            },
            topSpace(14)
        )

        preferencesError?.let(::showStatus)
        updateModeFields(selectedMode)
    }

    private fun switchMode(mode: ModelMode) {
        selectedMode = mode
        updateModeFields(mode)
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

    private fun validateConfigFields(config: CompanionConfig): String? = when {
        !CompanionPreferences.isAllowedModelUrl(config.mode, config.baseUrl) ->
            getString(
                if (config.mode == ModelMode.LOCAL) {
                    R.string.local_url_must_be_loopback
                } else {
                    R.string.api_url_must_be_https_or_loopback
                }
            )
        config.modelName.isBlank() -> getString(R.string.model_id_required)
        config.mode == ModelMode.API && config.apiKey.isBlank() -> getString(R.string.api_key_required)
        !config.strictSecurity && config.customProviderAuthority.isNotBlank() &&
            !CompanionPreferences.isValidAuthority(config.customProviderAuthority) ->
            getString(R.string.custom_authority_invalid)
        else -> null
    }

    private fun saveConfiguration(): CompanionConfig? {
        val config = CompanionConfig(
            mode = selectedMode,
            baseUrl = baseUrlField.text.toString().trim(),
            modelName = modelField.text.toString().trim(),
            apiKey = apiKeyField.text.toString().trim(),
            daymarkToken = daymarkTokenField.text.toString().trim(),
            compactLocalTools = compactLocalTools,
            strictSecurity = strictSecurity,
            customProviderAuthority = customAuthorityField.text.toString().trim()
        )
        validateConfigFields(config)?.let { validationError ->
            showStatus(validationError)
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
        val appContext = applicationContext
        showStatus(getString(R.string.model_connection_testing))
        backgroundExecutor.execute {
            val result = runCatching {
                CompanionLlmClient(config) {
                    DaymarkBridgeClient.forConfig(appContext, config)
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
        val appContext = applicationContext
        showStatus(getString(R.string.daymark_connection_testing))
        backgroundExecutor.execute {
            val result = runCatching {
                DaymarkBridgeClient.forConfig(appContext, config).listTools()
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
        validateConfigFields(config)?.let { validationError ->
            startOverlayPending = false
            showStatus(validationError)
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
            permissionRequestInFlight = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        openOverlayPermissionOrStart()
    }

    private fun openOverlayPermissionOrStart() {
        if (!Settings.canDrawOverlays(this)) {
            if (overlayPermissionRequested) {
                startOverlayPending = false
                showStatus(getString(R.string.overlay_permission_required))
                return
            }
            overlayPermissionRequested = true
            overlaySettingsInFlight = true
            val packageScopedIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            val intentToLaunch = if (packageScopedIntent.resolveActivity(packageManager) != null) {
                packageScopedIntent
            } else {
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            }
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(intentToLaunch, REQUEST_OVERLAY_PERMISSION)
            } catch (_: Exception) {
                overlaySettingsInFlight = false
                startOverlayPending = false
                showStatus(getString(R.string.overlay_permission_required))
            }
            return
        }
        startOverlayPending = false
        startForegroundService(Intent(this, FloatingAssistantService::class.java).apply {
            action = FloatingAssistantService.ACTION_SHOW
            putExtra(
                FloatingAssistantService.EXTRA_START_COLLAPSED,
                OverlayPreferences.read(this@MainActivity).startMinimized
            )
        })
        finish()
    }

    private fun updateModeFields(mode: ModelMode) {
        val localActive = mode == ModelMode.LOCAL
        localModeButton.apply {
            background = if (localActive) {
                palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(9)).toFloat(), dp(1))
            } else {
                null
            }
            setTextColor(if (localActive) palette.primary else palette.mutedInk)
            typeface = if (localActive) fonts.semiBold else fonts.regular
        }
        apiModeButton.apply {
            background = if (!localActive) {
                palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(9)).toFloat(), dp(1))
            } else {
                null
            }
            setTextColor(if (!localActive) palette.primary else palette.mutedInk)
            typeface = if (!localActive) fonts.semiBold else fonts.regular
        }
        compactToolsRow.visibility = if (mode == ModelMode.LOCAL) View.VISIBLE else View.GONE
        localHelpText.visibility = if (mode == ModelMode.LOCAL) View.VISIBLE else View.GONE
        hostedPrivacyText.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
        apiKeyLabel.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
        apiKeyField.visibility = if (mode == ModelMode.API) View.VISIBLE else View.GONE
    }

    private fun applyStyle(style: CompanionThemeStyle) {
        CompanionStyleStore.write(this, style)
        palette = CompanionPalette.forContext(this)
        fonts = CompanionTypefaces.forContext(this)
        configureSystemBars()
        buildSettingsScreen()
        if (style == CompanionThemeStyle.MATCH_DAYMARK) refreshDaymarkAppearance()
    }

    private fun updateSecurityFields() {
        val relaxed = if (strictSecurity) View.GONE else View.VISIBLE
        relaxedWarningText.visibility = relaxed
        customAuthorityLabel.visibility = relaxed
        customAuthorityField.visibility = relaxed
    }

    /** Pulls Daymark's current theme in the background and redraws if it changed. */
    private fun refreshDaymarkAppearance() {
        if (CompanionStyleStore.read(this) != CompanionThemeStyle.MATCH_DAYMARK) return
        val config = runCatching { CompanionPreferences.read(this) }.getOrNull() ?: return
        if (config.daymarkToken.isBlank()) return
        val appContext = applicationContext
        backgroundExecutor.execute {
            val changed = runCatching { DaymarkAppearanceStore.refresh(appContext, config) }.getOrDefault(false)
            if (changed) runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                palette = CompanionPalette.forContext(this)
                fonts = CompanionTypefaces.forContext(this)
                configureSystemBars()
                buildSettingsScreen()
            }
        }
    }

    /** Title + description on the left, a switch on the right; the whole row toggles it. */
    private fun switchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(fieldLabel(title).apply {
            textSize = 14.5f
            typeface = fonts.medium
            setTextColor(palette.ink)
        })
        texts.addView(sectionDescription(description).apply { textSize = 12f }, topSpace(2))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        val switch = Switch(this).apply {
            isChecked = checked
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.onPrimary, palette.mutedInk)
            )
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(palette.primary, palette.surfaceVariant)
            )
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(switch)
        row.setOnClickListener { switch.toggle() }
        return row
    }

    private fun paperCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(18)).toFloat(), dp(1))
        setPadding(dp(16), dp(15), dp(16), dp(16))
    }

    private fun eyebrowLabel(value: String): TextView = TextView(this).apply {
        text = value
        textSize = 11f
        letterSpacing = 0.08f
        typeface = fonts.semiBold
        setTextColor(palette.primary)
    }

    private fun fieldLabel(value: String): TextView = TextView(this).apply {
        text = value
        textSize = 12f
        typeface = fonts.medium
        setTextColor(palette.mutedInk)
    }

    private fun hairlineDivider(): View = View(this).apply {
        setBackgroundColor(palette.outline)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    /** A segmented row of mutually exclusive options that redraws itself when one is picked. */
    private fun <T> optionRow(options: List<Pair<T, String>>, current: () -> T, onSelect: (T) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val tabs = options.map { (value, label) ->
            value to segmentedTab(label) {}.also { tab ->
                row.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        fun render() {
            val selectedValue = current()
            tabs.forEach { (value, tab) ->
                val selected = value == selectedValue
                tab.background = if (selected) palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(9)).toFloat(), dp(1)) else null
                tab.setTextColor(if (selected) palette.primary else palette.mutedInk)
                tab.typeface = if (selected) fonts.semiBold else fonts.regular
            }
        }
        tabs.forEach { (value, tab) ->
            tab.setOnClickListener {
                onSelect(value)
                render()
            }
        }
        render()
        return row
    }

    private fun segmentedTab(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        typeface = fonts.medium
        gravity = Gravity.CENTER
        minHeight = dp(36)
        setPadding(dp(8), dp(7), dp(8), dp(7))
        setOnClickListener { onClick() }
    }

    private fun editField(hintText: String, value: String, password: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText
            setHintTextColor(palette.mutedInk)
            setTextColor(palette.ink)
            setText(value)
            textSize = 14f
            typeface = fonts.regular
            minHeight = dp(46)
            background = palette.roundedBox(palette.canvas, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            if (password) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            layoutParams = matchWrap()
        }

    private fun sectionDescription(value: String): TextView =
        TextView(this).apply {
            text = value
            textSize = 13f
            typeface = fonts.regular
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(palette.mutedInk)
        }

    private fun primaryButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            typeface = fonts.semiBold
            setTextColor(palette.onPrimary)
            background = palette.roundedBox(palette.primary, null, dp(palette.radius(14)).toFloat(), 0)
            stateListAnimator = null
            minHeight = dp(50)
            setOnClickListener { action() }
            layoutParams = matchWrap()
        }

    private fun secondaryButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            typeface = fonts.medium
            setTextColor(palette.ink)
            background = palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
            stateListAnimator = null
            minHeight = dp(44)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { action() }
            layoutParams = matchWrap()
        }

    private fun textAction(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 12.5f
            typeface = fonts.medium
            setTextColor(palette.primary)
            gravity = Gravity.CENTER
            minHeight = dp(38)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { action() }
        }

    private fun showStatus(value: String) {
        if (::statusText.isInitialized) {
            statusText.text = value
            statusCard.visibility = if (value.isBlank()) View.GONE else View.VISIBLE
            statusCard.alpha = 0f
            statusCard.animate().alpha(1f).setDuration(150L).start()
        }
    }

    private fun matchWrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun topSpace(dpValue: Int): LinearLayout.LayoutParams = matchWrap().apply {
        topMargin = dp(dpValue)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_START_ASSISTANT = "com.daymark.companion.action.START_ASSISTANT"
        private const val REQUEST_NOTIFICATIONS = 3001
        private const val REQUEST_OVERLAY_PERMISSION = 3002
        private const val OVERLAY_RECHECK_DELAY_MILLIS = 150L
    }
}
