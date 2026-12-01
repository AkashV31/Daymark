package com.daymark.app.notifications

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.daymark.app.DaymarkApplication
import com.daymark.app.data.AiIntegrationConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
            if (!config.localLlmEnabled) {
                return response(
                    ok = false,
                    resultJson = errorJson("LLM_DISABLED", "Enable the local LLM integration in Daymark settings.")
                )
            }

            val suppliedToken = extras?.getString(EXTRA_AUTH_TOKEN).orEmpty()
            if (!AiIntegrationConfigStore.tokenMatches(appContext, suppliedToken)) {
                return response(
                    ok = false,
                    resultJson = errorJson("UNAUTHORIZED", "The bridge token is missing or invalid.")
                )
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
            val registry = DaymarkToolRegistry(daymarkApp)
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
                                )
                            }
                        }
                    )
                return response(ok = true, resultJson = result.toString())
            }
            val result = runBlocking(Dispatchers.IO) {
                registry.execute(method, arguments)
            }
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

    companion object {
        const val EXTRA_AUTH_TOKEN = "auth_token"
        const val RESULT_OK = "ok"
        const val RESULT_JSON = "result_json"
        const val METHOD_LIST_TOOLS = "tools/list"
        private const val TAG = "DaymarkAiBridge"
    }
}
