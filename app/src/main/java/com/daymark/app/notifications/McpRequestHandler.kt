package com.daymark.app.notifications

import com.daymark.app.DaymarkApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.json.JSONArray
import org.json.JSONObject

/** MCP JSON-RPC adapter for the shared Daymark tool registry. */
internal class McpRequestHandler(private val app: DaymarkApplication) {
    private val registry by lazy { DaymarkToolRegistry(app) }

    suspend fun handle(request: JSONObject): McpResponse {
        val id = request.opt("id")
        val method = request.optString("method")
        if (method.startsWith("notifications/")) return McpResponse(202, "")

        val result = when (method) {
            "initialize" -> JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("capabilities", JSONObject().put("tools", JSONObject()))
                .put("serverInfo", JSONObject().put("name", "daymark").put("version", SERVER_VERSION))
            "ping" -> JSONObject()
            "tools/list" -> JSONObject().put("tools", tools())
            "tools/call" -> return callTool(request.optJSONObject("params") ?: JSONObject(), id)
            else -> return error(id, METHOD_NOT_FOUND, "Method not found: $method")
        }
        return McpResponse(200, JSONObject().put("jsonrpc", JSON_RPC_VERSION).put("id", id).put("result", result).toString())
    }

    private suspend fun callTool(params: JSONObject, id: Any?): McpResponse {
        val name = params.optString("name")
        val argumentsElement = params.optJSONObject("arguments") ?: JSONObject()
        val arguments = try {
            Json.parseToJsonElement(argumentsElement.toString()) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: return error(id, INVALID_PARAMS, "Tool arguments must be a JSON object.")
        val result = registry.execute(name, arguments)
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
        registry.definitions().forEach { definition ->
            put(
                JSONObject()
                    .put("name", definition.name)
                    .put("description", definition.description)
                    .put("inputSchema", JSONObject(definition.inputSchema().toString()))
            )
        }
    }

    private fun error(id: Any?, code: Int, message: String) = McpResponse(
        200,
        JSONObject().put("jsonrpc", JSON_RPC_VERSION).put("id", id)
            .put("error", JSONObject().put("code", code).put("message", message)).toString()
    )

    companion object {
        private const val PROTOCOL_VERSION = "2025-03-26"
        private const val SERVER_VERSION = "1.0.0"
        private const val JSON_RPC_VERSION = "2.0"
        private const val METHOD_NOT_FOUND = -32601
        private const val INVALID_PARAMS = -32602
    }
}

internal data class McpResponse(val status: Int, val body: String)
