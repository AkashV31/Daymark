package com.daymark.app.notifications

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.daymark.app.DaymarkApplication
import com.daymark.app.ai.tools.UserOnlyTools
import com.daymark.app.data.AiIntegrationConfigStore
import com.daymark.app.data.AppearancePreferencesStore
import com.daymark.app.data.UserPreferencesEntity
import com.daymark.app.ui.theme.AppearanceSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.SerializationException
import org.json.JSONObject

class DaymarkAiBridgeProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        return try {
            val appContext = context?.applicationContext
                ?: return response(
                    ok = false,
                    resultJson = errorJson("UNAVAILABLE", "Daymark is not available.")
                )
            val config = AiIntegrationConfigStore.snapshot(appContext)
            if (!config.companionAccessEnabled) {
                return response(
                    ok = false,
                    resultJson = errorJson(
                        "ACCESS_DISABLED",
                        "Turn on Companion app access in Daymark Settings → AI assistant & companion access."
                    )
                )
            }

            if (config.strictBridgeSecurity && !isOfficialCompanion(appContext, callingPackage)) {
                return response(
                    ok = false,
                    resultJson = errorJson(
                        "UNTRUSTED_CALLER",
                        "Daymark's Strict security only allows the official Daymark Companion. To connect another app you trust, turn off Strict security in Daymark Settings → Security."
                    )
                )
            }

            val suppliedToken = extras?.getString(EXTRA_AUTH_TOKEN).orEmpty()
            if (!AiIntegrationConfigStore.tokenMatches(appContext, suppliedToken)) {
                return response(
                    ok = false,
                    resultJson = errorJson(
                        "UNAUTHORIZED",
                        "The bridge token is missing or out of date. In Daymark open Settings → AI assistant & companion access, tap \"Copy token for companion app\", then paste it into the companion's settings."
                    )
                )
            }

            if (method == METHOD_APPEARANCE) {
                val daymarkApp = appContext as? DaymarkApplication
                    ?: return response(false, errorJson("UNAVAILABLE", "Daymark services are not available."))
                val preferences = runBlocking(Dispatchers.IO) {
                    withTimeoutOrNull(CALL_TIMEOUT_MILLIS) { daymarkApp.database.preferenceDao().get() }
                } ?: UserPreferencesEntity()
                val appearance = AppearancePreferencesStore.get(appContext)
                val snapshot = AppearanceSnapshot.toJson(
                    context = appContext,
                    themeKey = preferences.themeKey,
                    accentKey = preferences.accentKey,
                    designStyle = appearance.designStyle,
                    fontChoice = appearance.fontChoice
                )
                return response(ok = true, resultJson = snapshot.toString())
            }

            val arguments = try {
                Json.parseToJsonElement(arg ?: "{}") as? JsonObject
            } catch (_: SerializationException) {
                null
            } ?: run {
                return response(
                    ok = false,
                    resultJson = errorJson("INVALID_ARGUMENT", "Tool arguments must be a JSON object.")
                )
            }
            val daymarkApp = appContext as? DaymarkApplication
                ?: return response(
                    ok = false,
                    resultJson = errorJson("UNAVAILABLE", "Daymark services are not available.")
                )
            val registry = daymarkApp.toolRegistry
            if (method == METHOD_LIST_TOOLS) {
                val result = JSONObject()
                    .put("ok", true)
                    .put(
                        "tools",
                        org.json.JSONArray().apply {
                            registry.definitions().forEach { definition ->
                                put(
                                    JSONObject()
                                        .put("name", definition.name)
                                        .put("description", definition.description)
                                        .put("inputSchema", JSONObject(definition.inputSchema().toString()))
                                        .put("userOnly", definition.name in UserOnlyTools.names)
                                )
                            }
                        }
                    )
                return response(ok = true, resultJson = result.toString())
            }
            // Binder threads are limited; never let a slow tool pin one indefinitely.
            val result = runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(CALL_TIMEOUT_MILLIS) { registry.execute(method, arguments) }
            } ?: return response(
                ok = false,
                resultJson = errorJson("TIMEOUT", "Daymark took too long to run $method.")
            )
            response(result.ok, result.compactJson())
        } catch (error: Throwable) {
            Log.e(TAG, "AI bridge call failed.", error)
            response(
                ok = false,
                resultJson = errorJson("INTERNAL", "Daymark could not complete the bridge request.")
            )
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private fun response(ok: Boolean, resultJson: String): Bundle =
        Bundle().apply {
            putBoolean(RESULT_OK, ok)
            putString(RESULT_JSON, resultJson)
        }

    private fun errorJson(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("error", code)
            .put("message", message)
            .toString()

    /** The caller is the Daymark Companion and signed with the same key as this app. */
    private fun isOfficialCompanion(context: Context, caller: String?): Boolean =
        caller == COMPANION_PACKAGE &&
            context.packageManager.checkSignatures(context.packageName, caller) == PackageManager.SIGNATURE_MATCH

    companion object {
        private const val COMPANION_PACKAGE = "com.daymark.companion"
        const val EXTRA_AUTH_TOKEN = "auth_token"
        const val RESULT_OK = "ok"
        const val RESULT_JSON = "result_json"
        const val METHOD_LIST_TOOLS = "tools/list"
        const val METHOD_APPEARANCE = "daymark/appearance"
        private const val CALL_TIMEOUT_MILLIS = 20_000L
        private const val TAG = "DaymarkAiBridge"
    }
}
