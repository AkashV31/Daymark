package com.daymark.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.security.MessageDigest
import java.net.URI
import java.net.URISyntaxException
import java.util.Base64

data class AiIntegrationConfig(
    val mcpEnabled: Boolean = false,
    val mcpAllowLan: Boolean = false,
    val mcpPort: Int = DEFAULT_MCP_PORT,
    val mcpBearerToken: String = "",
    val localLlmEnabled: Boolean = false,
    /** Lets the separate companion app use Daymark's tools through the bridge provider. */
    val companionAccessEnabled: Boolean = false,
    /**
     * Strict security (default): the bridge provider only answers the official Daymark Companion
     * signed with Daymark's key. Off: any app holding the bearer token may connect.
     */
    val strictBridgeSecurity: Boolean = true,
    val llmBaseUrl: String = DEFAULT_LLM_BASE_URL,
    val llmModelName: String = DEFAULT_LLM_MODEL
) {
    companion object {
        const val DEFAULT_MCP_PORT = 8765
        const val DEFAULT_LLM_BASE_URL = "http://127.0.0.1:8080/v1"
        const val DEFAULT_LLM_MODEL = "Qwen3-4B-Instruct-2507"
    }
}

object AiIntegrationConfigStore {
    private const val PREFERENCES = "daymark_ai_integration"
    private const val KEY_MIGRATION_COMPLETE = "legacy_mcp_migrated"
    private const val KEY_MCP_ENABLED = "mcp_enabled"
    private const val KEY_MCP_ALLOW_LAN = "mcp_allow_lan"
    private const val KEY_MCP_PORT = "mcp_port"
    private const val KEY_MCP_TOKEN = "mcp_bearer_token"
    private const val KEY_LLM_ENABLED = "local_llm_enabled"
    private const val KEY_COMPANION_ENABLED = "companion_access_enabled"
    private const val KEY_STRICT_SECURITY = "strict_bridge_security"
    private const val KEY_LLM_BASE_URL = "llm_base_url"
    private const val KEY_LLM_MODEL = "llm_model_name"

    private const val LEGACY_PREFERENCES = "daymark_agent_bridge"
    private const val LEGACY_KEY_ENABLED = "enabled"
    private const val LEGACY_KEY_TOKEN = "token"

    private val lock = Any()
    private val mutableConfig = MutableStateFlow(AiIntegrationConfig())
    private var initialized = false
    private var preferences: SharedPreferences? = null

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { changed, _ ->
        synchronized(lock) {
            if (initialized) mutableConfig.value = readConfig(changed)
        }
    }

    fun observe(context: Context): StateFlow<AiIntegrationConfig> {
        initialize(context)
        return mutableConfig.asStateFlow()
    }

    fun snapshot(context: Context): AiIntegrationConfig {
        initialize(context)
        return mutableConfig.value
    }

    fun isLocalLlmEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(KEY_LLM_ENABLED, false)

    fun update(
        context: Context,
        transform: (AiIntegrationConfig) -> AiIntegrationConfig
    ): AiIntegrationConfig {
        initialize(context)
        synchronized(lock) {
            val updated = transform(mutableConfig.value)
            require(updated.mcpPort in 1..65535) { "MCP port must be between 1 and 65535." }
            require(isAllowedLlmBaseUrl(updated.llmBaseUrl)) {
                "Use HTTPS or a loopback HTTP URL for the local LLM."
            }
            require(updated.llmModelName.isNotBlank()) { "LLM model name cannot be empty." }
            val needsToken = updated.mcpEnabled || updated.localLlmEnabled || updated.companionAccessEnabled
            val withToken = if (needsToken && updated.mcpBearerToken.isBlank()) {
                updated.copy(mcpBearerToken = generateToken())
            } else {
                updated
            }
            val prefs = requireNotNull(preferences)
            prefs.edit()
                .putBoolean(KEY_MCP_ENABLED, withToken.mcpEnabled)
                .putBoolean(KEY_MCP_ALLOW_LAN, withToken.mcpAllowLan)
                .putInt(KEY_MCP_PORT, withToken.mcpPort)
                .putString(KEY_MCP_TOKEN, withToken.mcpBearerToken)
                .putBoolean(KEY_LLM_ENABLED, withToken.localLlmEnabled)
                .putBoolean(KEY_COMPANION_ENABLED, withToken.companionAccessEnabled)
                .putBoolean(KEY_STRICT_SECURITY, withToken.strictBridgeSecurity)
                .putString(KEY_LLM_BASE_URL, withToken.llmBaseUrl)
                .putString(KEY_LLM_MODEL, withToken.llmModelName)
                .apply()
            mutableConfig.value = withToken
            return withToken
        }
    }

    fun regenerateToken(context: Context): AiIntegrationConfig =
        update(context) { it.copy(mcpBearerToken = generateToken()) }

    fun tokenMatches(context: Context, suppliedToken: String): Boolean {
        val expected = snapshot(context).mcpBearerToken
        if (expected.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            suppliedToken.toByteArray(Charsets.UTF_8)
        )
    }

    fun isAllowedLlmBaseUrl(value: String): Boolean {
        val uri = try {
            URI(value.trim())
        } catch (_: URISyntaxException) {
            return false
        }
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase()?.removeSurrounding("[", "]") ?: return false
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return false
        if (uri.port != -1 && uri.port !in 1..65535) return false
        return scheme == "https" || (
            scheme == "http" && host in setOf("localhost", "127.0.0.1", "::1")
        )
    }

    private fun initialize(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appContext = context.applicationContext
            val prefs = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val legacy = appContext.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_MIGRATION_COMPLETE, false)) {
                val oldBridgeWasEnabled = legacy.getBoolean(LEGACY_KEY_ENABLED, false)
                val oldToken = prefs.getString(KEY_MCP_TOKEN, legacy.getString(LEGACY_KEY_TOKEN, "")).orEmpty()
                prefs.edit()
                    .putBoolean(KEY_MCP_ENABLED, prefs.getBoolean(KEY_MCP_ENABLED, oldBridgeWasEnabled))
                    .putBoolean(KEY_MCP_ALLOW_LAN, prefs.getBoolean(KEY_MCP_ALLOW_LAN, oldBridgeWasEnabled))
                    .putInt(KEY_MCP_PORT, prefs.getInt(KEY_MCP_PORT, AiIntegrationConfig.DEFAULT_MCP_PORT))
                    .putString(KEY_MCP_TOKEN, oldToken.ifBlank { if (oldBridgeWasEnabled) generateToken() else "" })
                    .putBoolean(KEY_LLM_ENABLED, prefs.getBoolean(KEY_LLM_ENABLED, false))
                    .putString(KEY_LLM_BASE_URL, prefs.getString(KEY_LLM_BASE_URL, AiIntegrationConfig.DEFAULT_LLM_BASE_URL))
                    .putString(KEY_LLM_MODEL, prefs.getString(KEY_LLM_MODEL, AiIntegrationConfig.DEFAULT_LLM_MODEL))
                    .putBoolean(KEY_MIGRATION_COMPLETE, true)
                    .apply()
            }
            if (!prefs.contains(KEY_COMPANION_ENABLED)) {
                // Companion access used to ride on the in-app assistant toggle; keep existing setups working.
                prefs.edit().putBoolean(KEY_COMPANION_ENABLED, prefs.getBoolean(KEY_LLM_ENABLED, false)).apply()
            }
            preferences = prefs
            mutableConfig.value = readConfig(prefs)
            prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
            initialized = true
        }
    }

    private fun readConfig(prefs: SharedPreferences): AiIntegrationConfig = AiIntegrationConfig(
        mcpEnabled = prefs.getBoolean(KEY_MCP_ENABLED, false),
        mcpAllowLan = prefs.getBoolean(KEY_MCP_ALLOW_LAN, false),
        mcpPort = prefs.getInt(KEY_MCP_PORT, AiIntegrationConfig.DEFAULT_MCP_PORT),
        mcpBearerToken = prefs.getString(KEY_MCP_TOKEN, "").orEmpty(),
        localLlmEnabled = prefs.getBoolean(KEY_LLM_ENABLED, false),
        companionAccessEnabled = prefs.getBoolean(KEY_COMPANION_ENABLED, false),
        strictBridgeSecurity = prefs.getBoolean(KEY_STRICT_SECURITY, true),
        llmBaseUrl = prefs.getString(KEY_LLM_BASE_URL, AiIntegrationConfig.DEFAULT_LLM_BASE_URL).orEmpty(),
        llmModelName = prefs.getString(KEY_LLM_MODEL, AiIntegrationConfig.DEFAULT_LLM_MODEL).orEmpty()
    )

    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private const val TOKEN_BYTES = 32
}
