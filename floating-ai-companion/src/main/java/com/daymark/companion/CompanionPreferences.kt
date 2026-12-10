package com.daymark.companion

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.URI
import java.net.URISyntaxException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ModelMode {
    LOCAL,
    API
}

data class CompanionConfig(
    val mode: ModelMode = ModelMode.LOCAL,
    val baseUrl: String = DEFAULT_LOCAL_URL,
    val modelName: String = DEFAULT_LOCAL_MODEL,
    val apiKey: String = "",
    val daymarkToken: String = "",
    /** Send only the core tools to local models: much shorter prompts, better tool choice on small models. */
    val compactLocalTools: Boolean = true,
    /**
     * Strict security (default): only talk to the official Daymark app signed with this app's key,
     * and never follow HTTP redirects with the API key. Off lets developers connect another app
     * that implements the same bridge via [customProviderAuthority].
     */
    val strictSecurity: Boolean = true,
    /** Content-provider authority of a third-party bridge app; used only when strict security is off. */
    val customProviderAuthority: String = ""
) {
    companion object {
        const val DEFAULT_LOCAL_URL = "http://127.0.0.1:8080/v1"
        const val DEFAULT_LOCAL_MODEL = "Qwen3-4B-Instruct-2507"
        const val DEFAULT_API_URL = "https://api.openai.com/v1"
        /** Google's OpenAI-compatible Gemini endpoint, offered as the one-tap "Gemini" choice. */
        const val GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val DEFAULT_GEMINI_MODEL = "gemini-3-flash-preview"
    }
}

object CompanionPreferences {
    private const val PREFERENCES = "floating_companion"
    private const val KEY_MODE = "model_mode"
    private const val KEY_URL = "model_url"
    private const val KEY_MODEL = "model_name"
    private const val KEY_API_KEY = "api_key_encrypted"
    private const val KEY_DAYMARK_TOKEN = "daymark_token_encrypted"
    private const val KEY_COMPACT_LOCAL_TOOLS = "compact_local_tools"
    private const val KEY_STRICT_SECURITY = "strict_security"
    private const val KEY_CUSTOM_AUTHORITY = "custom_provider_authority"

    /** False on a fresh install, before anything has been saved. */
    fun hasSaved(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(KEY_MODE)

    fun read(context: Context): CompanionConfig {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val mode = runCatching {
            ModelMode.valueOf(preferences.getString(KEY_MODE, ModelMode.LOCAL.name).orEmpty())
        }.getOrDefault(ModelMode.LOCAL)
        val defaults = if (mode == ModelMode.LOCAL) {
            CompanionConfig.DEFAULT_LOCAL_URL to CompanionConfig.DEFAULT_LOCAL_MODEL
        } else {
            CompanionConfig.DEFAULT_API_URL to ""
        }
        return CompanionConfig(
            mode = mode,
            baseUrl = preferences.getString(KEY_URL, defaults.first).orEmpty(),
            modelName = preferences.getString(KEY_MODEL, defaults.second).orEmpty(),
            apiKey = SecretBox.decrypt(preferences.getString(KEY_API_KEY, null)),
            daymarkToken = SecretBox.decrypt(preferences.getString(KEY_DAYMARK_TOKEN, null)),
            compactLocalTools = preferences.getBoolean(KEY_COMPACT_LOCAL_TOOLS, true),
            strictSecurity = preferences.getBoolean(KEY_STRICT_SECURITY, true),
            customProviderAuthority = preferences.getString(KEY_CUSTOM_AUTHORITY, "").orEmpty()
        )
    }

    fun save(context: Context, config: CompanionConfig) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, config.mode.name)
            .putString(KEY_URL, config.baseUrl.trim())
            .putString(KEY_MODEL, config.modelName.trim())
            .putString(KEY_API_KEY, SecretBox.encrypt(config.apiKey))
            .putString(KEY_DAYMARK_TOKEN, SecretBox.encrypt(config.daymarkToken))
            .putBoolean(KEY_COMPACT_LOCAL_TOOLS, config.compactLocalTools)
            .putBoolean(KEY_STRICT_SECURITY, config.strictSecurity)
            .putString(KEY_CUSTOM_AUTHORITY, config.customProviderAuthority.trim())
            .apply()
    }

    /** Java-package-style authority, e.g. com.example.app.aibridge. */
    fun isValidAuthority(value: String): Boolean =
        value.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+"))

    fun isAllowedBaseUrl(value: String): Boolean {
        val uri = parseBaseUrl(value) ?: return false
        val scheme = uri.scheme.lowercase()
        return scheme == "https" || (scheme == "http" && uri.host.isLoopbackHost())
    }

    fun isLoopbackBaseUrl(value: String): Boolean =
        parseBaseUrl(value)?.let { it.scheme.lowercase() in setOf("http", "https") && it.host.isLoopbackHost() } == true

    fun isAllowedModelUrl(mode: ModelMode, value: String): Boolean =
        if (mode == ModelMode.LOCAL) isLoopbackBaseUrl(value) else isAllowedBaseUrl(value)

    private fun parseBaseUrl(value: String): URI? {
        val uri = try {
            URI(value.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase()?.removeSurrounding("[", "]") ?: return null
        if (scheme !in setOf("http", "https")) return null
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        if (uri.port != -1 && uri.port !in 1..65535) return null
        return uri
    }

    private fun String.isLoopbackHost(): Boolean = lowercase().removeSurrounding("[", "]") in
        setOf("localhost", "127.0.0.1", "::1")

    private object SecretBox {
        private const val KEY_ALIAS = "daymark_companion_secrets"
        private const val IV_LENGTH = 12

        fun encrypt(value: String): String {
            if (value.isEmpty()) return ""
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        }

        fun decrypt(value: String?): String {
            if (value.isNullOrEmpty()) return ""
            val payload = Base64.decode(value, Base64.NO_WRAP)
            require(payload.size > IV_LENGTH) { "Saved credentials are invalid. Re-enter them." }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, payload.copyOfRange(0, IV_LENGTH))
            )
            return cipher.doFinal(payload.copyOfRange(IV_LENGTH, payload.size)).toString(Charsets.UTF_8)
        }

        private fun secretKey(): SecretKey {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existingKey != null) return existingKey
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            )
            return generator.generateKey()
        }
    }
}
