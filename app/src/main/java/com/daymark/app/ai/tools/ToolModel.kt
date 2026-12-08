package com.daymark.app.ai.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ToolParameter(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String> = emptyList(),
    /** JSON-schema type of array items when [type] is "array". */
    val itemType: String? = null
)

class DaymarkToolDefinition(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>,
    val execute: suspend (ToolArgs) -> ToolResult
) {
    fun inputSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            parameters.forEach { parameter ->
                put(parameter.name, buildJsonObject {
                    put("type", parameter.type)
                    put("description", parameter.description)
                    if (parameter.enumValues.isNotEmpty()) {
                        put("enum", JsonArray(parameter.enumValues.map(::JsonPrimitive)))
                    }
                    if (parameter.type == "array") {
                        put("items", buildJsonObject { put("type", parameter.itemType ?: "string") })
                    }
                })
            }
        })
        val requiredNames = parameters.filter { it.required }.map { JsonPrimitive(it.name) }
        if (requiredNames.isNotEmpty()) put("required", JsonArray(requiredNames))
    }
}

data class ToolResult(val json: JsonObject) {
    val ok: Boolean
        get() = (json["ok"] as? JsonPrimitive)?.booleanOrNull == true

    val errorCode: String?
        get() = (json["error"] as? JsonPrimitive)?.takeIf { it.isString }?.content

    fun compactJson(): String = json.toString()

    companion object {
        fun success(fields: Map<String, JsonElement> = emptyMap()): ToolResult = ToolResult(
            buildJsonObject {
                put("ok", true)
                fields.forEach { (key, value) -> put(key, value) }
            }
        )

        fun failure(
            code: String,
            message: String,
            fields: Map<String, JsonElement> = emptyMap()
        ): ToolResult = ToolResult(
            buildJsonObject {
                put("ok", false)
                put("error", code)
                put("message", message)
                fields.forEach { (key, value) -> put(key, value) }
            }
        )
    }
}

/** Thrown inside a tool to abort with a ready-made result (validation, not found, ambiguity). */
internal class ToolFailure(val result: ToolResult) : Exception(result.compactJson())

internal fun invalidArgument(field: String, message: String): Nothing =
    throw ToolFailure(ToolResult.failure("INVALID_ARGUMENT", "$field: $message"))

/** Tools that only a human may call; AI clients must hide them from their models. */
object UserOnlyTools {
    const val CONFIRM_ACTION = "confirm_action"
    const val CANCEL_ACTION = "cancel_action"
    val names: Set<String> = setOf(CONFIRM_ACTION, CANCEL_ACTION)
}
