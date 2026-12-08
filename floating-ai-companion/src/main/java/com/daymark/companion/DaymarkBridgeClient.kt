package com.daymark.companion

import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

data class CompanionTool(
    val name: String,
    val description: String,
    val parameters: JSONObject,
    /** Human-only tools (confirm/cancel) that must never be offered to a model. */
    val userOnly: Boolean = false
)

/** Abstraction over Daymark's tool provider so LLM orchestration can be unit-tested. */
interface CompanionToolBridge {
    fun listTools(): List<CompanionTool>
    fun callTool(name: String, arguments: JSONObject): String
}

class DaymarkBridgeClient(
    context: Context,
    private val token: String,
    private val strictSecurity: Boolean = true,
    private val customAuthority: String = ""
) : CompanionToolBridge {
    private val appContext: Context = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    override fun listTools(): List<CompanionTool> {
        val result = callProvider(METHOD_LIST_TOOLS, JSONObject())
        if (!result.optBoolean("ok")) {
            throw IOException(result.optString("message", "Daymark rejected tool discovery."))
        }
        val tools = result.optJSONArray("tools")
            ?: throw IOException("Daymark returned an invalid tool list.")
        return (0 until tools.length()).mapNotNull { index ->
            val item = tools.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val schema = item.optJSONObject("inputSchema")
                ?: throw IOException("Daymark returned an invalid schema for $name.")
            CompanionTool(
                name = name,
                description = item.optString("description"),
                parameters = schema,
                userOnly = item.optBoolean("userOnly", name in USER_ONLY_TOOLS)
            )
        }
    }

    override fun callTool(name: String, arguments: JSONObject): String =
        callProvider(name, arguments).toString()

    /** Daymark's resolved theme (see DaymarkAppearance); same token and access switch as tools. */
    fun appearanceJson(): String = callProvider(METHOD_APPEARANCE, JSONObject()).toString()

    private fun callProvider(method: String, arguments: JSONObject): JSONObject {
        val authority = findAuthority(appContext)
        val extras = Bundle().apply {
            putString(EXTRA_AUTH_TOKEN, token)
        }
        val response = resolver.call(
            Uri.parse("content://$authority"),
            method,
            arguments.toString(),
            extras
        ) ?: throw IOException("Daymark returned no response.")
        val resultJson = response.getString(RESULT_JSON)
            ?: throw IOException("Daymark returned an empty result.")
        return try {
            JSONObject(resultJson)
        } catch (_: JSONException) {
            throw IOException("Daymark returned invalid JSON.")
        }
    }

    /**
     * Picks the provider to talk to. With strict security only an official Daymark package signed
     * with this app's key qualifies, so the token is never handed to an app that merely registered a
     * Daymark authority. With it off, a configured third-party authority (or any Daymark build) is used.
     */
    private fun findAuthority(context: Context): String {
        val packageManager = context.packageManager
        if (!strictSecurity) {
            val custom = customAuthority.trim()
            if (custom.isNotEmpty()) {
                packageManager.resolveContentProvider(custom, 0)
                    ?: throw IOException(
                        "No installed app provides \"$custom\". The app must be installed and declare the " +
                            "com.daymark.companion.action.BRIDGE_PROVIDER action so the companion can see it."
                    )
                return custom
            }
            return PROVIDER_AUTHORITIES.firstOrNull { packageManager.resolveContentProvider(it, 0) != null }
                ?: throw IOException("Install Daymark and enable AI tool access in its settings.")
        }
        var foundUntrusted = false
        for (authority in PROVIDER_AUTHORITIES) {
            val provider = packageManager.resolveContentProvider(authority, 0) ?: continue
            val trusted = provider.packageName in DAYMARK_PACKAGES &&
                packageManager.checkSignatures(context.packageName, provider.packageName) ==
                PackageManager.SIGNATURE_MATCH
            if (trusted) return authority
            foundUntrusted = true
        }
        throw IOException(
            if (foundUntrusted) {
                "The installed Daymark isn't signed with the same key as this companion. Install both apps from the same build, or turn off Strict security in the companion's Security settings."
            } else {
                "Install Daymark and enable AI tool access in its settings."
            }
        )
    }

    companion object {
        fun forConfig(context: Context, config: CompanionConfig) = DaymarkBridgeClient(
            context,
            config.daymarkToken,
            config.strictSecurity,
            config.customProviderAuthority
        )

        private const val EXTRA_AUTH_TOKEN = "auth_token"
        private const val RESULT_JSON = "result_json"
        private const val METHOD_LIST_TOOLS = "tools/list"
        private const val METHOD_APPEARANCE = "daymark/appearance"
        const val CONFIRM_ACTION = "confirm_action"
        const val CANCEL_ACTION = "cancel_action"
        const val UNDO_LAST_ACTION = "undo_last_action"
        val USER_ONLY_TOOLS = setOf(CONFIRM_ACTION, CANCEL_ACTION)
        private val DAYMARK_PACKAGES = setOf("com.daymark.app", "com.daymark.app.debug")
        private val PROVIDER_AUTHORITIES = listOf(
            "com.daymark.app.aibridge",
            "com.daymark.app.debug.aibridge"
        )
    }
}
