package com.daymark.app.notifications

import com.daymark.app.ai.tools.DaymarkToolDefinition
import com.daymark.app.ai.tools.ToolResult
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * MCP JSON-RPC adapter for the shared Daymark tool registry. Independent of Android so it can
 * be unit-tested: pass the registry's definitions and executor.
 */
internal class McpRequestHandler(
    private val definitions: () -> List<DaymarkToolDefinition>,
    private val execute: suspend (String, JsonObject) -> ToolResult
) {
    /** Handles one raw HTTP body. Returns HTTP status and a JSON body (empty for 202). */
    suspend fun handle(body: String): McpResponse {
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            return error(null, INVALID_REQUEST, "Batch requests are not supported; send one JSON-RPC message per request.", 400)
        }
        val request = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return error(null, PARSE_ERROR, "The request body is not valid JSON.", 400)
        }
        return handle(request)
    }

    suspend fun handle(request: JSONObject): McpResponse {
        val method = request.optString("method")
        val hasId = request.has("id") && !request.isNull("id")
        // Notifications and client responses carry no id and get no JSON-RPC reply.
        if (!hasId) return McpResponse(202, "")
        val id = request.opt("id")
        if (request.optString("jsonrpc") != JSON_RPC_VERSION || method.isBlank()) {
            return error(id, INVALID_REQUEST, "Expected a JSON-RPC 2.0 request with a method.")
        }

        val result = when (method) {
            "initialize" -> JSONObject()
                .put("protocolVersion", negotiateVersion(request.optJSONObject("params")?.optString("protocolVersion")))
                .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                .put("serverInfo", JSONObject().put("name", "daymark").put("version", SERVER_VERSION))
                .put(
                    "instructions",
                    "Daymark is the user's personal planner. Tools that delete or bulk-edit return " +
                        "CONFIRMATION_REQUIRED; ask the user, and call confirm_action only after they approve."
                )
            "ping" -> JSONObject()
            "tools/list" -> JSONObject().put("tools", tools())
            "tools/call" -> return callTool(request.optJSONObject("params") ?: JSONObject(), id)
            else -> return error(id, METHOD_NOT_FOUND, "Method not found: $method")
        }
        return McpResponse(200, JSONObject().put("jsonrpc", JSON_RPC_VERSION).put("id", id).put("result", result).toString())
    }

    private suspend fun callTool(params: JSONObject, id: Any?): McpResponse {
        val name = params.optString("name")
        if (name.isBlank()) return error(id, INVALID_PARAMS, "params.name is required.")
        if (definitions().none { it.name == name }) return error(id, INVALID_PARAMS, "Unknown tool: $name")
        val argumentsElement = params.optJSONObject("arguments") ?: JSONObject()
        val arguments = try {
            Json.parseToJsonElement(argumentsElement.toString()) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return error(id, INVALID_PARAMS, "Tool arguments must be a JSON object.")
        val result = execute(name, arguments)
        val toolResult = JSONObject()
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", result.compactJson())))
            .put("structuredContent", JSONObject(result.compactJson()))
            .put("isError", !result.ok)
        return McpResponse(
            200,
            JSONObject()
                .put("jsonrpc", JSON_RPC_VERSION)
                .put("id", id)
                .put("result", toolResult)
                .toString()
        )
    }

    private fun tools() = JSONArray().apply {
        definitions().forEach { definition ->
            put(
                JSONObject()
                    .put("name", definition.name)
                    .put("description", definition.description)
                    .put("inputSchema", JSONObject(definition.inputSchema().toString()))
            )
        }
    }

    companion object {
        const val JSON_RPC_VERSION = "2.0"
        const val SERVER_VERSION = "2.0.0"
        val SUPPORTED_VERSIONS = listOf("2025-06-18", "2025-03-26")
        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602

        /** Echo the client's version when supported, else offer the newest one we speak. */
        fun negotiateVersion(requested: String?): String =
            requested?.takeIf { it in SUPPORTED_VERSIONS } ?: SUPPORTED_VERSIONS.first()

        fun error(id: Any?, code: Int, message: String, status: Int = 200) = McpResponse(
            status,
            JSONObject()
                .put("jsonrpc", JSON_RPC_VERSION)
                .put("id", id ?: JSONObject.NULL)
                .put("error", JSONObject().put("code", code).put("message", message))
                .toString()
        )
    }
}

internal data class McpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
)
