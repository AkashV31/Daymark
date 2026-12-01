package com.daymark.companion

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class CompanionToolExecution(
    val name: String,
    val arguments: String,
    val result: String
)

class CompanionLlmClient(
    private val config: CompanionConfig,
    bridgeProvider: () -> DaymarkBridgeClient
) {
    private val activeConnection = AtomicReference<HttpURLConnection?>()
    private val bridge by lazy(LazyThreadSafetyMode.NONE, bridgeProvider)

    fun cancel() {
        activeConnection.getAndSet(null)?.disconnect()
    }

    fun testModel(): String {
        validateConfiguration()
        val modelIds = fetchModelIds()
        return if (config.modelName in modelIds) {
            "Connected. Model '${config.modelName}' is available."
        } else {
            "Connected, but '${config.modelName}' was not listed. Available models: ${modelIds.joinToString().ifBlank { "none" }}."
        }
    }

    fun send(prompt: String, onToolExecution: (CompanionToolExecution) -> Unit): String {
        validateConfiguration()
        require(prompt.isNotBlank()) { "Enter a message first." }
        val tools = bridge.listTools()
        if (tools.isEmpty()) throw IOException("Daymark did not provide any tools.")

        val currentTurn = mutableListOf(
            JSONObject()
                .put("role", "user")
                .put("content", prompt.trim())
        )
        conversationTurns += currentTurn
        while (conversationTurns.size > MAX_CONVERSATION_TURNS) conversationTurns.removeAt(0)
        var toolRounds = 0

        while (true) {
            val message = postChatCompletion(messagesForRequest(), tools)
            val content = message.opt("content") as? String ?: ""
            val calls = parseToolCalls(message, content)
            if (calls.isEmpty()) {
                val finalText = content.ifBlank { "The model returned an empty response." }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                return finalText
            }
            if (toolRounds >= MAX_TOOL_ROUNDS) {
                val finalText = content.replace(TOOL_CALL_PATTERN, "").trim()
                    .ifBlank { "Stopped after $MAX_TOOL_ROUNDS tool rounds." }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                return finalText
            }
            toolRounds++

            val callArray = JSONArray()
            calls.forEach { call ->
                callArray.put(
                    JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", call.name)
                                .put("arguments", call.arguments)
                        )
                )
            }
            currentTurn += JSONObject()
                .put("role", "assistant")
                .put("content", content.takeIf(String::isNotBlank) ?: JSONObject.NULL)
                .put("tool_calls", callArray)

            calls.forEach { call ->
                val result = if (call.parseError != null) {
                    errorResult("INVALID_ARGUMENT", call.parseError)
                } else {
                    val args = try {
                        JSONObject(call.arguments)
                    } catch (_: JSONException) {
                        null
                    }
                    if (args == null) {
                        errorResult("INVALID_ARGUMENT", "Tool arguments must be a JSON object.")
                    } else if (tools.none { it.name == call.name }) {
                        errorResult("UNKNOWN_TOOL", "Daymark does not provide '${call.name}'.")
                    } else {
                        try {
                            bridge.callTool(call.name, args)
                        } catch (error: Exception) {
                            errorResult("BRIDGE_ERROR", error.message ?: "Daymark could not run the tool.")
                        }
                    }
                }
                onToolExecution(CompanionToolExecution(call.name, call.arguments, result))
                currentTurn += JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", call.id)
                    .put("content", result)
            }
        }
    }

    private fun validateConfiguration() {
        require(CompanionPreferences.isAllowedModelUrl(config.mode, config.baseUrl)) {
            if (config.mode == ModelMode.LOCAL) {
                "Local mode must use a loopback URL: localhost, 127.0.0.1, or ::1."
            } else {
                "API mode requires HTTPS, or HTTP on a loopback address."
            }
        }
        require(config.modelName.isNotBlank()) { "Enter a model ID." }
        if (config.mode == ModelMode.API) {
            require(config.apiKey.isNotBlank()) { "Enter an API key for the hosted model." }
        }
    }

    private fun fetchModelIds(): List<String> {
        val connection = openConnection("/models", "GET", MODEL_TIMEOUT_MILLIS)
        try {
            val responseCode = connection.responseCode
            val body = readResponse(connection, responseCode)
            if (responseCode !in 200..299) throw httpError(responseCode, body)
            val data = JSONObject(body).optJSONArray("data")
                ?: throw IOException("The server returned an invalid /models response.")
            return (0 until data.length()).mapNotNull { index ->
                data.optJSONObject(index)?.optString("id")?.takeIf(String::isNotBlank)
            }
        } catch (_: JSONException) {
            throw IOException("The server returned an invalid /models response.")
        } finally {
            activeConnection.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    private fun postChatCompletion(messages: JSONArray, tools: List<CompanionTool>): JSONObject {
        val connection = openConnection("/chat/completions", "POST", CHAT_TIMEOUT_MILLIS)
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            val request = JSONObject()
                .put("model", config.modelName)
                .put("messages", messages)
                .put("temperature", TEMPERATURE)
                .put("max_tokens", MAX_TOKENS)
                .put("tools", tools.toOpenAiTools())
                .put("tool_choice", "auto")
            connection.outputStream.use { output ->
                output.write(request.toString().toByteArray(Charsets.UTF_8))
            }
            val responseCode = connection.responseCode
            val body = readResponse(connection, responseCode)
            if (responseCode !in 200..299) throw httpError(responseCode, body)
            val message = JSONObject(body)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
            return message ?: throw IOException("The model response did not contain a message.")
        } catch (_: JSONException) {
            throw IOException("The model server returned invalid JSON.")
        } finally {
            activeConnection.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    private fun openConnection(path: String, method: String, readTimeout: Int): HttpURLConnection {
        val connection = URL("${config.baseUrl.trimEnd('/')}$path")
            .openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = readTimeout
        if (config.mode == ModelMode.API) {
            connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
        }
        activeConnection.set(connection)
        return connection
    }

    private fun readResponse(connection: HttpURLConnection, responseCode: Int): String {
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            ?: throw IOException("The model server returned HTTP $responseCode.")
        return stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > MAX_RESPONSE_BYTES) {
                    throw IOException("The model response exceeded the size limit.")
                }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    private fun httpError(status: Int, body: String): IOException {
        val message = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf(String::isNotBlank)
        return IOException(message ?: "The model server returned HTTP $status.")
    }

    private fun messagesForRequest(): JSONArray = JSONArray().apply {
        put(JSONObject().put("role", "system").put("content", systemPrompt()))
        conversationTurns.forEach { turn -> turn.forEach(::put) }
    }

    private fun systemPrompt(): String {
        val zone = ZoneId.systemDefault()
        val now = OffsetDateTime.now(zone)
        val today = now.toLocalDate()
        val dateTable = (0 until DATE_TABLE_DAYS).joinToString(", ") { offset ->
            val date = today.plusDays(offset.toLong())
            "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} $date"
        }
        return """
            You are Daymark Companion, a concise personal productivity assistant.
            Local date-time with offset: $now
            Timezone ID: ${zone.id}
            Day of week: ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}
            Epoch milliseconds: ${now.toInstant().toEpochMilli()}
            Epoch day: ${today.toEpochDay()}
            Local date table for the next $DATE_TABLE_DAYS days: $dateTable
            For date and time arguments, use the user's local timezone. Choose dates from the table and pass dates as YYYY-MM-DD and times as HH:mm. Never compute or pass epoch values.
            Use Daymark tools for the supported tasks, reminders, agenda, notes, deadlines, and goal-progress actions. Ask a follow-up when a request is ambiguous. Never claim an action succeeded unless the tool result has ok=true.
        """.trimIndent()
    }

    private fun parseToolCalls(message: JSONObject, content: String): List<ParsedToolCall> {
        val responseCalls = message.optJSONArray("tool_calls")
        if (responseCalls != null && responseCalls.length() > 0) {
            return (0 until responseCalls.length()).mapNotNull { index ->
                val call = responseCalls.optJSONObject(index) ?: return@mapNotNull null
                val function = call.optJSONObject("function") ?: return@mapNotNull null
                val name = function.optString("name")
                val rawArguments = function.opt("arguments")
                val arguments = when (rawArguments) {
                    is String -> rawArguments
                    is JSONObject -> rawArguments.toString()
                    else -> "{}"
                }
                ParsedToolCall(
                    id = call.optString("id").ifBlank { "call_$index" },
                    name = name,
                    arguments = arguments
                )
            }
        }
        return TOOL_CALL_PATTERN.findAll(content).mapIndexed { index, match ->
            val raw = match.groupValues[1].trim()
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            val name = parsed?.optString("name").orEmpty()
            val rawArguments = parsed?.opt("arguments")
            val arguments = when (rawArguments) {
                is JSONObject -> rawArguments.toString()
                is String -> rawArguments
                else -> "{}"
            }
            ParsedToolCall(
                id = "fallback_call_$index",
                name = name,
                arguments = arguments,
                parseError = if (parsed == null || name.isBlank()) {
                    "Could not parse the model's <tool_call> JSON."
                } else {
                    null
                }
            )
        }.toList()
    }

    private fun List<CompanionTool>.toOpenAiTools(): JSONArray = JSONArray().apply {
        forEach { tool ->
            put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", tool.name)
                            .put("description", tool.description)
                            .put("parameters", tool.parameters)
                    )
            )
        }
    }

    private fun errorResult(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("error", code)
            .put("message", message)
            .toString()

    private data class ParsedToolCall(
        val id: String,
        val name: String,
        val arguments: String,
        val parseError: String? = null
    )

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 2_000
        private const val MODEL_TIMEOUT_MILLIS = 2_000
        private const val CHAT_TIMEOUT_MILLIS = 120_000
        private const val MAX_RESPONSE_BYTES = 2_000_000
        private const val MAX_TOOL_ROUNDS = 4
        private const val MAX_CONVERSATION_TURNS = 8
        private const val MAX_TOKENS = 512
        private const val TEMPERATURE = 0.3
        private const val DATE_TABLE_DAYS = 14
        private val TOOL_CALL_PATTERN = Regex("<tool_call>\\s*(.*?)\\s*</tool_call>", RegexOption.DOT_MATCHES_ALL)
    }

    private val conversationTurns = mutableListOf<MutableList<JSONObject>>()
}
