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
    private var provider = Provider.GEMINI
    private lateinit var providerTabs: List<Pair<Provider, TextView>>
    private lateinit var providerHelp: TextView
    private lateinit var endpointLabel: TextView
    private var setupExpanded = false
    private var advancedExpanded = false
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
    private lateinit var daymarkTestButton: Button
    private lateinit var daymarkResult: TextView
    private lateinit var modelTestButton: Button
    private lateinit var modelResult: TextView
    private lateinit var notificationRowDescription: TextView
    private lateinit var startButton: Button
    private lateinit var stopAction: TextView
    private lateinit var statusText: TextView
    private lateinit var backgroundExecutor: ExecutorService
    private var screenBuilt = false
    private var startOverlayPending = false
    private var overlayPermissionRequested = false
    private var overlaySettingsInFlight = false

    private enum class ResultState { TESTING, OK, WARNING, ERROR }

    /** What the user picks; maps onto [ModelMode] plus a preset endpoint for Gemini. */
    private enum class Provider { GEMINI, OTHER, LOCAL }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = CompanionPalette.forContext(this)
        fonts = CompanionTypefaces.forContext(this)
        backgroundExecutor = Executors.newSingleThreadExecutor()
        buildSettingsScreen()
        configureSystemBars()
        DisplayRefresh.preferHighestRate(window)
        if (intent?.action == ACTION_START_ASSISTANT) startOverlayPending = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_START_ASSISTANT) {
            startOverlayPending = true
            overlayPermissionRequested = false
            overlaySettingsInFlight = false
        }
    }

    override fun onResume() {
        super.onResume()
        refreshDaymarkAppearance()
        updateRunningState()
        updateNotificationRow()
        if (startOverlayPending && !overlaySettingsInFlight) {
            startOverlayWhenReady()
        }
    }

    override fun onPause() {
        // Settings save themselves; there is no Save button to forget.
        persistQuietly()
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) updateNotificationRow()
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
        currentWindow.navigationBarColor = palette.surface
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
        val freshInstall = !CompanionPreferences.hasSaved(this)
        provider = when {
            freshInstall -> Provider.GEMINI
            saved.mode == ModelMode.LOCAL -> Provider.LOCAL
            saved.baseUrl.trimEnd('/') == CompanionConfig.GEMINI_API_URL -> Provider.GEMINI
            else -> Provider.OTHER
        }
        selectedMode = if (provider == Provider.LOCAL) ModelMode.LOCAL else ModelMode.API
        val initialUrl = if (provider == Provider.GEMINI) CompanionConfig.GEMINI_API_URL else saved.baseUrl
        val initialModel = if (freshInstall) CompanionConfig.DEFAULT_GEMINI_MODEL else saved.modelName
        val setupComplete = !freshInstall && saved.daymarkToken.isNotBlank() && validateConfigFields(saved) == null
        val activeStyle = CompanionStyleStore.read(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(palette.canvas)
        }
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(palette.canvas)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content)
        }
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.canvas)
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
            addView(scrollView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(hairlineDivider())
            addView(bottomBar, matchWrap())
        }
        setContentView(root)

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

        // Step 1 - Connect Daymark
        val bridgeCard = paperCard()
        val modelCard = paperCard()
        bridgeCard.addView(eyebrowLabel("1 · " + getString(R.string.connect_daymark_section).uppercase()))
        bridgeCard.addView(sectionDescription(getString(R.string.connect_daymark_instructions)), topSpace(6))
        bridgeCard.addView(fieldLabel(getString(R.string.bearer_token_label)), topSpace(12))
        daymarkTokenField = editField(getString(R.string.daymark_token_hint), saved.daymarkToken, password = true)
        bridgeCard.addView(daymarkTokenField, topSpace(4))
        daymarkTestButton = secondaryButton(getString(R.string.test_connection)) { testDaymarkConnection() }
        bridgeCard.addView(daymarkTestButton, topSpace(10))
        daymarkResult = resultLine()
        bridgeCard.addView(daymarkResult, topSpace(8))

        // Once everything is set up, the two steps fold into a one-glance summary.
        if (setupComplete) {
            val readyCard = paperCard()
            readyCard.addView(eyebrowLabel(getString(R.string.ready_section).uppercase()))
            val readyDaymark = resultLine()
            readyCard.addView(readyDaymark, topSpace(10))
            val providerName = getString(
                when (provider) {
                    Provider.GEMINI -> R.string.provider_gemini
                    Provider.OTHER -> R.string.provider_other
                    Provider.LOCAL -> R.string.provider_local
                }
            )
            readyCard.addView(
                sectionDescription(getString(R.string.ready_model_line, saved.modelName, providerName)),
                topSpace(10)
            )
            readyCard.addView(
                textAction(getString(R.string.edit_setup)) {
                    setupExpanded = true
                    readyCard.visibility = View.GONE
                    bridgeCard.visibility = View.VISIBLE
                    modelCard.visibility = View.VISIBLE
                }.apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), dp(8), dp(4))
                },
                topSpace(2)
            )
            content.addView(readyCard, topSpace(18))
            if (!setupExpanded) {
                bridgeCard.visibility = View.GONE
                modelCard.visibility = View.GONE
                checkDaymarkQuietly(saved, readyDaymark)
            } else {
                readyCard.visibility = View.GONE
            }
        }
        content.addView(bridgeCard, topSpace(if (setupComplete) 14 else 18))

        // Step 2 - AI model
        modelCard.addView(eyebrowLabel("2 · " + getString(R.string.model_section).uppercase()))
        val modeTray = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(12)).toFloat(), dp(1))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        providerTabs = listOf(
            Provider.GEMINI to R.string.provider_gemini,
            Provider.OTHER to R.string.provider_other,
            Provider.LOCAL to R.string.provider_local
        ).map { (option, label) ->
            option to segmentedTab(getString(label)) { selectProvider(option) }.also { tab ->
                modeTray.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        modelCard.addView(modeTray, topSpace(10))
        providerHelp = sectionDescription("").apply {
            textSize = 12f
            setTextIsSelectable(true)
        }
        modelCard.addView(providerHelp, topSpace(8))

        endpointLabel = fieldLabel(getString(R.string.endpoint_url_label))
        modelCard.addView(endpointLabel, topSpace(12))
        baseUrlField = editField(getString(R.string.model_url_hint), initialUrl)
        modelCard.addView(baseUrlField, topSpace(4))
        modelCard.addView(fieldLabel(getString(R.string.model_id_label)), topSpace(10))
        modelField = editField(getString(R.string.model_id_hint), initialModel)
        modelCard.addView(modelField, topSpace(4))
        apiKeyLabel = fieldLabel(getString(R.string.api_key_description))
        apiKeyField = editField(getString(R.string.api_key_hint), saved.apiKey, password = true)
        modelCard.addView(apiKeyLabel, topSpace(10))
        modelCard.addView(apiKeyField, topSpace(4))

        compactLocalTools = saved.compactLocalTools
        compactToolsRow = switchRow(
            title = getString(R.string.compact_tools_title),
            description = getString(R.string.compact_tools_description),
            checked = saved.compactLocalTools
        ) { checked -> compactLocalTools = checked }
        modelCard.addView(compactToolsRow, topSpace(12))
        localHelpText = sectionDescription(getString(R.string.local_model_help)).apply {
            textSize = 12f
            setTextIsSelectable(true)
        }
        modelCard.addView(localHelpText, topSpace(8))
        hostedPrivacyText = sectionDescription(getString(R.string.hosted_api_privacy)).apply { textSize = 12f }
        modelCard.addView(hostedPrivacyText, topSpace(10))
        modelTestButton = secondaryButton(getString(R.string.test_connection)) { testModelConnection() }
        modelCard.addView(modelTestButton, topSpace(12))
        modelResult = resultLine()
        modelCard.addView(modelResult, topSpace(8))
        content.addView(modelCard, topSpace(14))

        // Floating bubble behaviour
        val overlayCard = paperCard()
        overlayCard.addView(eyebrowLabel(getString(R.string.floating_bubble_section).uppercase()))
        overlayCard.addView(fieldLabel(getString(R.string.idle_style_section)), topSpace(10))
        overlayCard.addView(
            optionRow(
                listOf(IdleStyle.BUBBLE to getString(R.string.idle_style_bubble), IdleStyle.EDGE to getString(R.string.idle_style_edge)),
                current = { OverlayPreferences.read(this).idleStyle },
                onSelect = { choice -> OverlayPreferences.update(this) { it.copy(idleStyle = choice) } }
            ),
            topSpace(6)
        )
        overlayCard.addView(
            optionRow(
                listOf(EdgeSide.LEFT to getString(R.string.edge_side_left), EdgeSide.RIGHT to getString(R.string.edge_side_right)),
                current = { OverlayPreferences.read(this).side },
                onSelect = { choice -> OverlayPreferences.update(this) { it.copy(side = choice) } }
            ),
            topSpace(8)
        )
        overlayCard.addView(
            switchRow(
                title = getString(R.string.start_minimized),
                description = getString(R.string.start_minimized_description),
                checked = OverlayPreferences.read(this).startMinimized
            ) { checked -> OverlayPreferences.update(this@MainActivity) { it.copy(startMinimized = checked) } },
            topSpace(12)
        )
        overlayCard.addView(notificationControlsRow(), topSpace(8))
        content.addView(overlayCard, topSpace(14))

        // Appearance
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

        // Security (advanced)
        val securityCard = paperCard()
        val advancedBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val advancedToggle = TextView(this).apply {
            textSize = 11f
            letterSpacing = 0.08f
            typeface = fonts.semiBold
            setTextColor(palette.primary)
            minHeight = dp(32)
            gravity = Gravity.CENTER_VERTICAL
        }
        fun renderAdvanced() {
            val open = advancedExpanded || !strictSecurity
            advancedToggle.text = getString(R.string.advanced_section).uppercase() + if (open) "  ▴" else "  ▾"
            advancedBody.visibility = if (open) View.VISIBLE else View.GONE
        }
        advancedToggle.setOnClickListener {
            advancedExpanded = !advancedExpanded
            renderAdvanced()
        }
        securityCard.addView(advancedToggle, matchWrap())
        securityCard.addView(advancedBody, matchWrap())
        strictSecurity = saved.strictSecurity
        advancedBody.addView(
            fieldLabel(getString(R.string.security_section)),
            topSpace(6)
        )
        advancedBody.addView(
            switchRow(
                title = getString(R.string.strict_security_title),
                description = getString(R.string.strict_security_description),
                checked = saved.strictSecurity
            ) { checked ->
                strictSecurity = checked
                updateSecurityFields()
            },
            topSpace(10)
        )
        relaxedWarningText = sectionDescription(getString(R.string.strict_security_off_warning)).apply {
            textSize = 12f
            setTextColor(palette.toolErrorInk)
        }
        advancedBody.addView(relaxedWarningText, topSpace(10))
        customAuthorityLabel = fieldLabel(getString(R.string.custom_authority_label))
        advancedBody.addView(customAuthorityLabel, topSpace(10))
        customAuthorityField = editField(getString(R.string.custom_authority_hint), saved.customProviderAuthority)
        advancedBody.addView(customAuthorityField, topSpace(4))
        advancedBody.addView(sectionDescription(getString(R.string.security_always_on)).apply { textSize = 12f }, topSpace(10))
        content.addView(securityCard, topSpace(14))
        updateSecurityFields()
        renderAdvanced()

        content.addView(
            sectionDescription(getString(R.string.shortcut_help)).apply {
                textSize = 12f
                gravity = Gravity.CENTER_HORIZONTAL
            },
            topSpace(16)
        )

        // Pinned bottom bar: one clear primary action, always visible.
        statusText = TextView(this).apply {
            textSize = 12.5f
            typeface = fonts.medium
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(palette.toolErrorInk)
            visibility = View.GONE
        }
        bottomBar.addView(statusText, matchWrap().apply { bottomMargin = dp(8) })
        startButton = primaryButton(getString(R.string.start_floating_assistant)) { onStartPressed() }
        bottomBar.addView(startButton)
        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        footerRow.addView(
            sectionDescription(getString(R.string.overlay_reassurance)).apply { textSize = 11.5f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        stopAction = textAction(getString(R.string.stop)) {
            startOverlayPending = false
            stopService(Intent(this, FloatingAssistantService::class.java))
            // The service stops asynchronously; reflect the change immediately.
            setRunningUi(false)
        }
        footerRow.addView(stopAction)
        bottomBar.addView(footerRow, topSpace(6))

        screenBuilt = true
        preferencesError?.let(::showStatus)
        updateProviderFields()
        updateRunningState()
        updateNotificationRow()
    }

    private fun onStartPressed() {
        val config = currentConfig()
        if (config.daymarkToken.isBlank()) {
            setResult(daymarkResult, ResultState.ERROR, getString(R.string.daymark_token_required))
            showStatus(getString(R.string.daymark_token_required))
            return
        }
        validateConfigFields(config)?.let { error ->
            setResult(modelResult, ResultState.ERROR, error)
            showStatus(error)
            return
        }
        if (!persist(config)) return
        showStatus("")
        startOverlayPending = true
        overlayPermissionRequested = false
        overlaySettingsInFlight = false
        startOverlayWhenReady()
    }

    private fun selectProvider(option: Provider) {
        val previous = provider
        provider = option
        selectedMode = if (option == Provider.LOCAL) ModelMode.LOCAL else ModelMode.API
        val url = baseUrlField.text.toString().trim()
        val model = modelField.text.toString().trim()
        val presetModels = setOf("", CompanionConfig.DEFAULT_GEMINI_MODEL, CompanionConfig.DEFAULT_LOCAL_MODEL)
        when (option) {
            Provider.GEMINI -> {
                baseUrlField.setText(CompanionConfig.GEMINI_API_URL)
                if (previous != Provider.GEMINI && !model.startsWith("gemini")) modelField.setText(CompanionConfig.DEFAULT_GEMINI_MODEL)
            }
            Provider.OTHER -> {
                if (url.isBlank() || url == CompanionConfig.GEMINI_API_URL || url == CompanionConfig.DEFAULT_LOCAL_URL) {
                    baseUrlField.setText(CompanionConfig.DEFAULT_API_URL)
                }
                if (previous != Provider.OTHER && model in presetModels) modelField.setText("")
            }
            Provider.LOCAL -> {
                if (url.isBlank() || url == CompanionConfig.GEMINI_API_URL || url == CompanionConfig.DEFAULT_API_URL) {
                    baseUrlField.setText(CompanionConfig.DEFAULT_LOCAL_URL)
                }
                if (previous != Provider.LOCAL && model in presetModels) modelField.setText(CompanionConfig.DEFAULT_LOCAL_MODEL)
            }
        }
        updateProviderFields()
        modelResult.visibility = View.GONE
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

    private fun currentConfig(): CompanionConfig = CompanionConfig(
        mode = selectedMode,
        baseUrl = if (provider == Provider.GEMINI) CompanionConfig.GEMINI_API_URL else baseUrlField.text.toString().trim(),
        modelName = modelField.text.toString().trim(),
        apiKey = apiKeyField.text.toString().trim(),
        daymarkToken = daymarkTokenField.text.toString().trim(),
        compactLocalTools = compactLocalTools,
        strictSecurity = strictSecurity,
        customProviderAuthority = customAuthorityField.text.toString().trim()
    )

    /** Saves [config]; only a failure is worth telling the user about. */
    private fun persist(config: CompanionConfig): Boolean = try {
        CompanionPreferences.save(this, config)
        true
    } catch (error: Exception) {
        showStatus(error.message ?: "Could not securely save the settings.")
        false
    }

    /**
     * Saves whatever is on screen, without any message. Incomplete values are fine to keep:
     * Test, Start and the overlay all validate before using them.
     */
    private fun persistQuietly() {
        if (!screenBuilt) return
        runCatching { CompanionPreferences.save(this, currentConfig()) }
    }

    private fun testModelConnection() {
        val config = currentConfig()
        validateConfigFields(config)?.let { error ->
            setResult(modelResult, ResultState.ERROR, error)
            return
        }
        if (!persist(config)) return
        val appContext = applicationContext
        setResult(modelResult, ResultState.TESTING, getString(R.string.model_connection_testing))
        setBusy(modelTestButton, true)
        backgroundExecutor.execute {
            val result = runCatching {
                CompanionLlmClient(config) { DaymarkBridgeClient.forConfig(appContext, config) }.testModel()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setBusy(modelTestButton, false)
                result.onSuccess { message ->
                    setResult(modelResult, if (message.startsWith("Connected.")) ResultState.OK else ResultState.WARNING, message)
                }.onFailure { error ->
                    setResult(modelResult, ResultState.ERROR, error.message ?: "Could not reach the model server.")
                }
            }
        }
    }

    private fun testDaymarkConnection() {
        val config = currentConfig()
        if (config.daymarkToken.isBlank()) {
            setResult(daymarkResult, ResultState.ERROR, getString(R.string.daymark_token_required))
            return
        }
        persistQuietly()
        val appContext = applicationContext
        setResult(daymarkResult, ResultState.TESTING, getString(R.string.daymark_connection_testing))
        setBusy(daymarkTestButton, true)
        backgroundExecutor.execute {
            val result = runCatching { DaymarkBridgeClient.forConfig(appContext, config).listTools() }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                setBusy(daymarkTestButton, false)
                result.onSuccess { tools ->
                    setResult(
                        daymarkResult,
                        ResultState.OK,
                        resources.getQuantityString(R.plurals.daymark_tools_connected, tools.size, tools.size)
                    )
                }.onFailure { error ->
                    setResult(daymarkResult, ResultState.ERROR, error.message ?: "Could not connect to Daymark.")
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
        // Notification access is optional (see notificationControlsRow), so Start never asks for it.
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

    private fun notificationsAllowed(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Optional: lets the user add Open chat / Stop controls to the notification shade. */
    private fun notificationControlsRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(48)
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(fieldLabel(getString(R.string.notification_controls_title)).apply {
            textSize = 14.5f
            typeface = fonts.medium
            setTextColor(palette.ink)
        })
        notificationRowDescription = sectionDescription("").apply { textSize = 12f }
        row.addView(notificationRowDescription, topSpace(2))
        row.setOnClickListener {
            val prefs = getPreferences(MODE_PRIVATE)
            val askedBefore = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
            if (!notificationsAllowed() && !askedBefore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            } else {
                // Already decided once: Android only lets the user change it in system settings.
                runCatching {
                    startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    )
                }
            }
        }
        return row
    }

    private fun updateNotificationRow() {
        if (!::notificationRowDescription.isInitialized) return
        notificationRowDescription.text = getString(
            if (notificationsAllowed()) R.string.notification_controls_on else R.string.notification_controls_off
        )
    }

    private fun updateRunningState() {
        if (!::startButton.isInitialized) return
        setRunningUi(FloatingAssistantService.running)
    }

    private fun setRunningUi(running: Boolean) {
        startButton.text = getString(if (running) R.string.open_floating_assistant else R.string.start_floating_assistant)
        stopAction.visibility = if (running) View.VISIBLE else View.GONE
    }

    private fun updateProviderFields() {
        providerTabs.forEach { (option, tab) ->
            val selected = option == provider
            tab.background = if (selected) {
                palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(9)).toFloat(), dp(1))
            } else {
                null
            }
            tab.setTextColor(if (selected) palette.primary else palette.mutedInk)
            tab.typeface = if (selected) fonts.semiBold else fonts.regular
        }
        val local = provider == Provider.LOCAL
        val gemini = provider == Provider.GEMINI
        providerHelp.text = when (provider) {
            Provider.GEMINI -> getString(R.string.gemini_key_help)
            Provider.OTHER -> getString(R.string.other_api_help)
            Provider.LOCAL -> ""
        }
        if (gemini) android.text.util.Linkify.addLinks(providerHelp, android.text.util.Linkify.WEB_URLS)
        providerHelp.visibility = if (local) View.GONE else View.VISIBLE
        endpointLabel.visibility = if (gemini) View.GONE else View.VISIBLE
        baseUrlField.visibility = if (gemini) View.GONE else View.VISIBLE
        compactToolsRow.visibility = if (local) View.VISIBLE else View.GONE
        localHelpText.visibility = if (local) View.VISIBLE else View.GONE
        hostedPrivacyText.visibility = if (local) View.GONE else View.VISIBLE
        apiKeyLabel.visibility = if (local) View.GONE else View.VISIBLE
        apiKeyField.visibility = if (local) View.GONE else View.VISIBLE
    }

    /** Re-checks the saved Daymark link when the ready summary is shown; costs no model calls. */
    private fun checkDaymarkQuietly(config: CompanionConfig, target: TextView) {
        setResult(target, ResultState.TESTING, getString(R.string.daymark_connection_testing))
        val appContext = applicationContext
        backgroundExecutor.execute {
            val result = runCatching { DaymarkBridgeClient.forConfig(appContext, config).listTools() }
            runOnUiThread {
                if (isFinishing || isDestroyed || !target.isAttachedToWindow) return@runOnUiThread
                result.onSuccess { tools ->
                    setResult(target, ResultState.OK, resources.getQuantityString(R.plurals.daymark_tools_connected, tools.size, tools.size))
                }.onFailure { error ->
                    setResult(target, ResultState.ERROR, error.message ?: "Could not connect to Daymark.")
                }
            }
        }
    }

    private fun applyStyle(style: CompanionThemeStyle) {
        persistQuietly()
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
                persistQuietly()
                palette = CompanionPalette.forContext(this)
                fonts = CompanionTypefaces.forContext(this)
                configureSystemBars()
                buildSettingsScreen()
            }
        }
    }

    /** An inline result under a Test button: hidden until used, then testing / success / problem. */
    private fun resultLine(): TextView = TextView(this).apply {
        textSize = 12.5f
        typeface = fonts.medium
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(dp(12), dp(9), dp(12), dp(9))
        visibility = View.GONE
        layoutParams = matchWrap()
    }

    private fun setResult(view: TextView, state: ResultState, message: String) {
        val radius = dp(palette.radius(10)).toFloat()
        when (state) {
            ResultState.TESTING -> {
                view.text = message
                view.setTextColor(palette.mutedInk)
                view.background = palette.roundedBox(palette.surfaceVariant, palette.outline, radius, dp(1))
            }
            ResultState.OK -> {
                view.text = "✓  $message"
                view.setTextColor(palette.toolSuccessInk)
                view.background = palette.roundedBox(palette.toolSuccessBg, palette.toolSuccessBorder, radius, dp(1))
            }
            ResultState.WARNING -> {
                view.text = "!  $message"
                view.setTextColor(palette.ink)
                view.background = palette.roundedBox(palette.surfaceVariant, palette.outline, radius, dp(1))
            }
            ResultState.ERROR -> {
                view.text = "✕  $message"
                view.setTextColor(palette.toolErrorInk)
                view.background = palette.roundedBox(palette.toolErrorBg, palette.toolErrorBorder, radius, dp(1))
            }
        }
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).setDuration(140L).start()
        }
        // Make sure the result is on screen, e.g. when the keyboard is covering it.
        view.post { view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height), false) }
    }

    private fun setBusy(button: Button, busy: Boolean) {
        button.isEnabled = !busy
        button.alpha = if (busy) 0.55f else 1f
        button.text = getString(if (busy) R.string.testing_connection else R.string.test_connection)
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

    /** Problems that are not tied to one card (permissions, storage) appear above the Start button. */
    private fun showStatus(value: String) {
        if (!::statusText.isInitialized) return
        statusText.text = value
        statusText.visibility = if (value.isBlank()) View.GONE else View.VISIBLE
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
        private const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
    }
}
