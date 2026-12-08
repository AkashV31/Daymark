package com.daymark.app.ai

import com.daymark.app.DaymarkApplication
import com.daymark.app.data.AiIntegrationConfigStore
import com.daymark.app.ai.tools.ToolResult
import com.daymark.app.ai.tools.UserOnlyTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class LlmToolExecution(
    val name: String,
    val arguments: String,
    val result: ToolResult
)

class LocalLlmClient(
    private val app: DaymarkApplication,
    private val baseUrl: String,
    private val modelName: String
) {
    private val activeConnection = AtomicReference<HttpURLConnection?>()
    private val registry = app.toolRegistry
    private val conversationTurns = mutableListOf<MutableList<JSONObject>>()

    suspend fun clearHistory() = requestMutex.withLock {
        conversationTurns.clear()
    }

    suspend fun send(
        prompt: String,
        onToolExecution: suspend (LlmToolExecution) -> Unit
    ): String = requestMutex.withLock {
        require(AiIntegrationConfigStore.isLocalLlmEnabled(app)) {
            "Enable the local AI assistant in Daymark settings before sending a request."
        }
        require(AiIntegrationConfigStore.isAllowedLlmBaseUrl(baseUrl)) {
            "Use HTTPS or a loopback HTTP URL for the local LLM."
        }
        require(prompt.isNotBlank()) { "Enter a message first." }
        require(modelName.isNotBlank()) { "The local model ID is empty." }
        val currentTurn = mutableListOf(JSONObject().put("role", "user").put("content", prompt.trim()))
        var toolRounds = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            val assistantMessage = postChatCompletion(messagesForRequest(currentTurn))
            val rawContent = extractMessageText(assistantMessage)
            val toolCalls = parseToolCalls(assistantMessage, rawContent)
            if (toolCalls.isEmpty()) {
                val finalText = stripThinkingBlocks(rawContent).ifBlank {
                    "The local model returned an empty response."
                }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                commitTurn(currentTurn)
                return@withLock finalText
            }
            if (toolRounds >= MAX_TOOL_ROUNDS) {
                val finalText = stripThinkingBlocks(rawContent.replace(TOOL_CALL_PATTERN, "")).trim().ifBlank {
                    "Stopped after $MAX_TOOL_ROUNDS tool rounds to keep the request bounded."
                }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                commitTurn(currentTurn)
                return@withLock finalText
            }
            toolRounds++

            val toolCallsJson = JSONArray()
            toolCalls.forEach { call ->
                toolCallsJson.put(
                    JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", call.name)
                                .put("arguments", call.arguments)
                        )
                        .apply {
                            call.extraContent?.let { put("extra_content", it) }
                        }
                )
            }
            currentTurn +=
                JSONObject()
                    .put("role", "assistant")
                    .put("content", rawContent.takeIf(String::isNotBlank) ?: JSONObject.NULL)
                    .put("tool_calls", toolCallsJson)

            for (call in toolCalls) {
                currentCoroutineContext().ensureActive()
                val parsedArguments = parseArguments(call.arguments)
                val result = when {
                    call.parseError != null -> ToolResult.failure("INVALID_ARGUMENT", call.parseError)
                    parsedArguments == null -> ToolResult.failure(
                        "INVALID_ARGUMENT",
                        "Tool arguments must be a JSON object."
                    )
                    call.name in UserOnlyTools.names -> ToolResult.failure(
                        "USER_ONLY",
                        "Only the user can confirm or cancel actions, using the buttons shown in the chat."
                    )
                    else -> registry.execute(call.name, stripNullFields(parsedArguments))
                }
                onToolExecution(
                    LlmToolExecution(
                        name = call.name,
                        arguments = call.arguments,
                        result = result
                    )
                )
                currentTurn +=
                    JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", call.id)
                        .put("content", result.compactJson())
            }
        }
        ""
    }

    /** Runs confirm_action / cancel_action on the user's behalf; never exposed to the model. */
    suspend fun resolveConfirmation(confirmationId: String, approve: Boolean): ToolResult {
        val name = if (approve) UserOnlyTools.CONFIRM_ACTION else UserOnlyTools.CANCEL_ACTION
        return registry.execute(name, JsonObject(mapOf("confirmationId" to JsonPrimitive(confirmationId))))
    }

    /** Restores the most recent delete made through Daymark's tools. */
    suspend fun undoLastAction(): ToolResult = registry.execute("undo_last_action", JsonObject(emptyMap()))

    fun cancel() {
        activeConnection.getAndSet(null)?.disconnect()
    }

    private fun commitTurn(turn: MutableList<JSONObject>) {
        conversationTurns += turn
        while (conversationTurns.size > MAX_CONVERSATION_TURNS) conversationTurns.removeAt(0)
    }

    private suspend fun postChatCompletion(messages: JSONArray): JSONObject =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val connection = URL("${baseUrl.trimEnd('/')}/chat/completions")
                .openConnection() as HttpURLConnection
            activeConnection.set(connection)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
                connection.readTimeout = READ_TIMEOUT_MILLIS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                val request = JSONObject()
                    .put("model", modelName)
                    .put("messages", messages)
                    .put("temperature", TEMPERATURE)
                    .put("max_tokens", MAX_TOKENS)
                    .put("tools", toolsJson())
                    .put("tool_choice", "auto")
                connection.outputStream.use { output ->
                    output.write(request.toString().toByteArray(Charsets.UTF_8))
                }
                currentCoroutineContext().ensureActive()
                val responseCode = connection.responseCode
                val responseStream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val responseBody = responseStream?.use(::readLimitedResponse).orEmpty()
                if (responseCode !in 200..299) {
                    throw IOException(extractHttpErrorMessage(responseCode, responseBody))
                }
                val response = try {
                    JSONObject(responseBody)
                } catch (_: JSONException) {
                    throw IOException("The local LLM server returned invalid JSON.")
                }
                response.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?: throw IOException("The local LLM response did not contain a message.")
            } finally {
                activeConnection.compareAndSet(connection, null)
                connection.disconnect()
            }
        }

    private fun extractHttpErrorMessage(status: Int, body: String): String {
        val message = runCatching {
            val trimmed = body.trim()
            val json = if (trimmed.startsWith("[")) {
                JSONArray(trimmed).optJSONObject(0)
            } else {
                JSONObject(trimmed)
            }
            val errorObj = json?.optJSONObject("error")
            listOfNotNull(
                errorObj?.optString("message"),
                if (json?.opt("error") is String) json.optString("error") else null,
                json?.optString("message"),
                json?.optString("detail")
            ).firstOrNull { it.isNotBlank() }
        }.getOrNull()
        return message ?: "The local LLM server returned HTTP $status."
    }

    private fun toolsJson(): JSONArray = JSONArray().apply {
        registry.modelDefinitions().forEach { definition ->
            put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", definition.name)
                            .put("description", definition.description)
                            .put("parameters", JSONObject(definition.inputSchema().toString()))
                    )
            )
        }
    }

    private fun messagesForRequest(pendingTurn: List<JSONObject>): JSONArray = JSONArray().apply {
        put(JSONObject().put("role", "system").put("content", systemPrompt()))
        conversationTurns.forEach { turn -> turn.forEach(::put) }
        pendingTurn.forEach(::put)
    }

    private fun extractMessageText(message: JSONObject): String {
        val content = message.opt("content")
        return when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (index in 0 until content.length()) {
                    val part = content.opt(index)
                    when (part) {
                        is String -> append(part)
                        is JSONObject -> {
                            val type = part.optString("type")
                            if (type.isBlank() || type == "text" || type == "output_text") {
                                append(part.optString("text"))
                            }
                        }
                    }
                }
            }
            else -> ""
        }
    }

    private fun stripThinkingBlocks(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.contains("<think>")) return trimmed
        val stripped = THINK_BLOCK_PATTERN.replace(trimmed, "").trim()
        return stripped.ifBlank { trimmed }
    }

    private fun parseToolCalls(message: JSONObject, content: String): List<ParsedToolCall> {
        val calls = message.optJSONArray("tool_calls")
        if (calls != null && calls.length() > 0) {
            return (0 until calls.length()).mapNotNull { index ->
                val call = calls.optJSONObject(index) ?: return@mapNotNull null
                val function = call.optJSONObject("function") ?: return@mapNotNull null
                val name = function.optString("name").trim()
                val argsValue = function.opt("arguments")
                val arguments = when (argsValue) {
                    is String -> argsValue.trim().ifBlank { "{}" }
                    is JSONObject -> argsValue.toString()
                    else -> "{}"
                }
                ParsedToolCall(
                    id = call.optString("id").ifBlank { "call_$index" },
                    name = name,
                    arguments = arguments,
                    parseError = if (name.isBlank()) "Model returned a tool call without a function name." else null,
                    extraContent = call.optJSONObject("extra_content")
                )
            }
        }

        return TOOL_CALL_PATTERN.findAll(content).mapIndexed { index, match ->
            val raw = stripCodeFence(match.groupValues[1].trim())
            val parsed = try {
                Json.parseToJsonElement(raw) as? JsonObject
            } catch (_: SerializationException) {
                null
            }
            val name = parsed?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val args = parsed?.get("arguments")
            val argsText = when (args) {
                is JsonObject -> args.toString()
                is JsonPrimitive -> args.contentOrNull?.trim()?.ifBlank { "{}" } ?: "{}"
                else -> "{}"
            }
            ParsedToolCall(
                id = "fallback_call_$index",
                name = name,
                arguments = argsText,
                parseError = if (parsed == null || name.isBlank()) {
                    "Could not parse the model's <tool_call> JSON."
                } else {
                    null
                }
            )
        }.toList()
    }

    private fun stripCodeFence(value: String): String {
        if (!value.startsWith("```")) return value
        val firstNewline = value.indexOf('\n')
        if (firstNewline < 0) return value
        val withoutStart = value.substring(firstNewline + 1)
        val endFence = withoutStart.lastIndexOf("```")
        return (if (endFence >= 0) withoutStart.substring(0, endFence) else withoutStart).trim()
    }

    private fun parseArguments(value: String): JsonObject? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return JsonObject(emptyMap())
        return try {
            Json.parseToJsonElement(trimmed) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
    }

    private fun stripNullFields(obj: JsonObject): JsonObject =
        JsonObject(obj.filterValues { it !is JsonNull })

    private fun systemPrompt(): String {
        val zone = ZoneId.systemDefault()
        val now = OffsetDateTime.now(zone)
        val today = now.toLocalDate()
        val dateTable = (0 until DATE_TABLE_DAYS).joinToString(", ") { offset ->
            val date = today.plusDays(offset.toLong())
            "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} $date"
        }
        return """
            You are Daymark, a concise on-device personal productivity assistant with full access to the user's Daymark planner.
            Local date-time with offset: $now
            Timezone ID: ${zone.id}
            Day of week: ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}
            Local date table for the next $DATE_TABLE_DAYS days: $dateTable
        """.trimIndent() + "\n" + DaymarkAssistantRules.TEXT
    }

    private fun readLimitedResponse(input: java.io.InputStream): String {
        val buffer = ByteArray(8_192)
        val output = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > MAX_RESPONSE_BYTES) {
                throw IOException("The local LLM response exceeded the size limit.")
            }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private data class ParsedToolCall(
        val id: String,
        val name: String,
        val arguments: String,
        val parseError: String? = null,
        val extraContent: JSONObject? = null
    )

    companion object {
        private val requestMutex = Mutex()
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val READ_TIMEOUT_MILLIS = 120_000
        private const val MAX_RESPONSE_BYTES = 2_000_000
        private const val MAX_TOOL_ROUNDS = 6
        private const val MAX_CONVERSATION_TURNS = 8
        private const val MAX_TOKENS = 1024
        private const val TEMPERATURE = 0.3
        private const val DATE_TABLE_DAYS = 14
        private val TOOL_CALL_PATTERN = Regex("<tool_call>\\s*(.*?)\\s*</tool_call>", RegexOption.DOT_MATCHES_ALL)
        private val THINK_BLOCK_PATTERN = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    }
}
