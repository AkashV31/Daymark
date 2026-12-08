package com.daymark.companion

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class CompanionToolExecution(
    val name: String,
    val arguments: String,
    val result: String
)

/** A destructive action Daymark parked until the user taps Confirm. */
data class PendingConfirmation(val confirmationId: String, val summary: String) {
    companion object {
        fun from(resultJson: String): PendingConfirmation? {
            val json = runCatching { JSONObject(resultJson) }.getOrNull() ?: return null
            if (json.optString("error") != "CONFIRMATION_REQUIRED") return null
            val id = json.optString("confirmationId").takeIf(String::isNotBlank) ?: return null
            return PendingConfirmation(id, json.optString("summary").ifBlank { "Confirm this change." })
        }
    }
}

/** Signals that the user or service lifecycle cancelled an active companion request. */
class CompanionCancelledException(message: String = "Request cancelled.") : IOException(message)

class CompanionLlmClient(
    private val config: CompanionConfig,
    private val bridgeProvider: () -> CompanionToolBridge
) {
    private val activeConnection = AtomicReference<HttpURLConnection?>()
    private val requestSequence = AtomicLong(0L)
    private val cancelledUpTo = AtomicLong(0L)
    private val historyLock = Any()
    private val conversationTurns = mutableListOf<MutableList<JSONObject>>()
    private val bridgeLock = Any()
    private var cachedBridge: CompanionToolBridge? = null
    private var cachedTools: List<CompanionTool>? = null

    fun cancel() {
        cancelledUpTo.set(requestSequence.get())
        activeConnection.getAndSet(null)?.disconnect()
    }

    fun clearHistory() {
        synchronized(historyLock) {
            conversationTurns.clear()
        }
    }

    fun testModel(): String {
        validateConfiguration()
        val requestId = requestSequence.incrementAndGet()
        ensureNotCancelled(requestId)
        val modelIds = fetchModelIds(requestId)
        val matched = modelIds.any { it == config.modelName || it == "models/${config.modelName}" }
        return if (matched) {
            "Connected. Model '${config.modelName}' is available."
        } else {
            val preview = when {
                modelIds.isEmpty() -> "none"
                modelIds.size <= MAX_MODEL_PREVIEW -> modelIds.joinToString()
                else -> "${modelIds.take(MAX_MODEL_PREVIEW).joinToString()} (+${modelIds.size - MAX_MODEL_PREVIEW} more)"
            }
            "Connected, but '${config.modelName}' was not listed. Available models: $preview."
        }
    }

    fun send(prompt: String, onToolExecution: (CompanionToolExecution) -> Unit): String {
        validateConfiguration()
        require(prompt.isNotBlank()) { "Enter a message first." }
        val requestId = requestSequence.incrementAndGet()
        ensureNotCancelled(requestId)

        val (bridge, tools) = bridgeAndModelTools()

        val currentTurn = mutableListOf(
            JSONObject()
                .put("role", "user")
                .put("content", withCurrentTime(prompt.trim()))
        )
        var toolRounds = 0
        // Calls (name + arguments) that already failed in this request; repeating one can't help.
        val failedCalls = mutableSetOf<String>()

        while (true) {
            ensureNotCancelled(requestId)
            val message = postChatCompletion(requestId, messagesForRequest(currentTurn), tools)
            val rawContent = extractMessageText(message)
            val calls = parseToolCalls(message, rawContent)
            if (calls.isEmpty()) {
                val finalText = stripThinkingBlocks(rawContent).ifBlank {
                    "The model returned an empty response."
                }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                commitTurn(currentTurn)
                return finalText
            }
            if (toolRounds >= MAX_TOOL_ROUNDS) {
                val stripped = stripThinkingBlocks(rawContent.replace(TOOL_CALL_PATTERN, "")).trim()
                val finalText = stripped.ifBlank { "Stopped after $MAX_TOOL_ROUNDS tool rounds." }
                currentTurn += JSONObject().put("role", "assistant").put("content", finalText)
                commitTurn(currentTurn)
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
                        .apply {
                            call.extraContent?.let { put("extra_content", it) }
                        }
                )
            }
            currentTurn += JSONObject()
                .put("role", "assistant")
                .put("content", rawContent.takeIf(String::isNotBlank) ?: JSONObject.NULL)
                .put("tool_calls", callArray)

            calls.forEach { call ->
                ensureNotCancelled(requestId)
                val signature = call.name + " " + call.arguments.trim()
                val result = if (signature in failedCalls) {
                    errorResult(
                        "REPEATED_FAILURE",
                        "This exact call already failed. Do not retry it; tell the user what went wrong or change the arguments."
                    )
                } else {
                    executeToolCall(call, tools, bridge).also { outcome ->
                        if (!ToolDebugSummary.isSuccessResult(outcome) && PendingConfirmation.from(outcome) == null) failedCalls += signature
                    }
                }
                ensureNotCancelled(requestId)
                onToolExecution(CompanionToolExecution(call.name, call.arguments, result))
                currentTurn += JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", call.id)
                    .put("content", result)
            }
        }
    }

    /** Confirm (or cancel) a parked action on the user's behalf. Never offered to the model. */
    fun resolveConfirmation(confirmationId: String, approve: Boolean): String {
        val name = if (approve) DaymarkBridgeClient.CONFIRM_ACTION else DaymarkBridgeClient.CANCEL_ACTION
        return callBridgeDirect(name, JSONObject().put("confirmationId", confirmationId))
    }

    fun undoLastAction(): String = callBridgeDirect(DaymarkBridgeClient.UNDO_LAST_ACTION, JSONObject())

    private fun callBridgeDirect(name: String, arguments: JSONObject): String = try {
        bridgeAndModelTools().first.callTool(name, arguments)
    } catch (error: Exception) {
        errorResult("BRIDGE_ERROR", error.message ?: "Daymark could not run $name.")
    }

    /** Tools are fetched once per client; the model only ever sees non user-only tools. */
    private fun bridgeAndModelTools(): Pair<CompanionToolBridge, List<CompanionTool>> = synchronized(bridgeLock) {
        val bridge = cachedBridge ?: bridgeProvider().also { cachedBridge = it }
        val tools = cachedTools ?: bridge.listTools().filterNot { it.userOnly || it.name in DaymarkBridgeClient.USER_ONLY_TOOLS }
            .let { all -> if (usesCompactTools()) all.filter { it.name in COMPACT_LOCAL_TOOLS } else all }
            .also { if (it.isEmpty()) throw IOException("Daymark did not provide any tools.") }
            .also { cachedTools = it }
        bridge to tools
    }

    /** Turns "connection refused" into something a person can act on. */
    private fun friendlyConnectionError(error: IOException): IOException {
        if (error !is java.net.ConnectException) return error
        val endpoint = runCatching { URL(config.baseUrl).let { "${it.host}:${it.port}" } }.getOrDefault(config.baseUrl)
        return IOException(
            if (config.mode == ModelMode.LOCAL) {
                "Can't reach the local model at $endpoint. Start llama-server in Termux again " +
                    "(Android may have closed it to free memory), then retry."
            } else {
                "Can't reach the model server at $endpoint. Check your connection and the endpoint URL."
            },
            error
        )
    }

    /** Small on-device models choose tools better, and answer sooner, from a short list. */
    internal fun usesCompactTools(): Boolean = config.mode == ModelMode.LOCAL && config.compactLocalTools

    private fun executeToolCall(
        call: ParsedToolCall,
        tools: List<CompanionTool>,
        bridge: CompanionToolBridge
    ): String {
        if (call.parseError != null) {
            return errorResult("INVALID_ARGUMENT", call.parseError)
        }
        val parsedArgs = parseToolArguments(call.arguments)
            ?: return errorResult("INVALID_ARGUMENT", "Tool arguments must be a JSON object.")
        if (call.name in DaymarkBridgeClient.USER_ONLY_TOOLS) {
            return errorResult("USER_ONLY", "Only the user can confirm or cancel, using the buttons in the chat.")
        }
        if (tools.none { it.name == call.name }) {
            return errorResult("UNKNOWN_TOOL", "Daymark does not provide '${call.name}'.")
        }
        val cleanedArgs = stripNullFields(parsedArgs)
        return try {
            bridge.callTool(call.name, cleanedArgs)
        } catch (error: Exception) {
            errorResult("BRIDGE_ERROR", error.message ?: "Daymark could not run the tool.")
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

    private fun fetchModelIds(requestId: Long): List<String> {
        val connection = openConnection(requestId, "/models", "GET", MODEL_TIMEOUT_MILLIS)
        try {
            val responseCode = connection.responseCode
            val body = readResponse(requestId, connection, responseCode)
            if (responseCode !in 200..299) throw httpError(responseCode, body)
            return parseModelIds(body)
        } catch (cancelled: CompanionCancelledException) {
            throw cancelled
        } catch (io: IOException) {
            if (isCancelled(requestId)) throw CompanionCancelledException()
            throw friendlyConnectionError(io)
        } catch (_: JSONException) {
            throw IOException("The server returned an invalid /models response.")
        } finally {
            activeConnection.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    private fun postChatCompletion(
        requestId: Long,
        messages: JSONArray,
        tools: List<CompanionTool>
    ): JSONObject {
        // On-device models read the first (uncached) prompt slowly, so give them longer.
        val timeout = if (config.mode == ModelMode.LOCAL) LOCAL_CHAT_TIMEOUT_MILLIS else CHAT_TIMEOUT_MILLIS
        val connection = openConnection(requestId, "/chat/completions", "POST", timeout)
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
            ensureNotCancelled(requestId)
            val responseCode = connection.responseCode
            val body = readResponse(requestId, connection, responseCode)
            if (responseCode !in 200..299) throw httpError(responseCode, body)
            val message = JSONObject(body)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
            return message ?: throw IOException("The model response did not contain a message.")
        } catch (cancelled: CompanionCancelledException) {
            throw cancelled
        } catch (io: IOException) {
            if (isCancelled(requestId)) throw CompanionCancelledException()
            throw friendlyConnectionError(io)
        } catch (_: JSONException) {
            throw IOException("The model server returned invalid JSON.")
        } finally {
            activeConnection.compareAndSet(connection, null)
            connection.disconnect()
        }
    }

    private fun openConnection(
        requestId: Long,
        path: String,
        method: String,
        readTimeout: Int
    ): HttpURLConnection {
        val connection = URL("${config.baseUrl.trimEnd('/')}$path")
            .openConnection() as HttpURLConnection
        connection.requestMethod = method
        // Strict security: the API key only ever goes to the configured host (OpenAI-compatible
        // APIs don't redirect). Developers can relax this for proxies that do.
        connection.instanceFollowRedirects = !config.strictSecurity
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = readTimeout
        if (config.mode == ModelMode.API) {
            connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
        }
        activeConnection.set(connection)
        if (isCancelled(requestId)) {
            activeConnection.compareAndSet(connection, null)
            connection.disconnect()
            throw CompanionCancelledException()
        }
        return connection
    }

    private fun readResponse(
        requestId: Long,
        connection: HttpURLConnection,
        responseCode: Int
    ): String {
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            ?: throw IOException("The model server returned HTTP $responseCode.")
        return stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                ensureNotCancelled(requestId)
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

    private fun parseModelIds(body: String): List<String> {
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            val array = JSONArray(trimmed)
            return extractModelIdsFromArray(array)
        }
        val root = JSONObject(trimmed)
        val data = root.optJSONArray("data") ?: root.optJSONArray("models")
            ?: throw IOException("The server returned an invalid /models response.")
        return extractModelIdsFromArray(data)
    }

    private fun extractModelIdsFromArray(array: JSONArray): List<String> =
        (0 until array.length()).mapNotNull { index ->
            when (val item = array.opt(index)) {
                is JSONObject -> item.optString("id")
                    .ifBlank { item.optString("name") }
                    .takeIf(String::isNotBlank)
                is String -> item.takeIf(String::isNotBlank)
                else -> null
            }
        }

    private fun httpError(status: Int, body: String): IOException {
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
        return IOException(message ?: "The model server returned HTTP $status.")
    }

    private fun messagesForRequest(pendingTurn: List<JSONObject>): JSONArray = JSONArray().apply {
        put(JSONObject().put("role", "system").put("content", systemPrompt()))
        synchronized(historyLock) {
            conversationTurns.forEach { turn -> turn.forEach(::put) }
        }
        pendingTurn.forEach(::put)
    }

    /**
     * Records something the user did outside the model (e.g. tapped Confirm or Undo on a card) so
     * the model doesn't re-ask or claim the action is still pending. Stored as a user/assistant pair
     * so the conversation keeps alternating roles.
     */
    fun recordUserAction(note: String) {
        commitTurn(
            mutableListOf(
                JSONObject().put("role", "user").put("content", "[$note]"),
                JSONObject().put("role", "assistant").put("content", "Noted.")
            )
        )
    }

    private fun commitTurn(turn: MutableList<JSONObject>) {
        synchronized(historyLock) {
            conversationTurns += turn
            while (conversationTurns.size > MAX_CONVERSATION_TURNS) {
                conversationTurns.removeAt(0)
            }
        }
    }

    private fun isCancelled(requestId: Long): Boolean =
        cancelledUpTo.get() >= requestId || Thread.currentThread().isInterrupted

    private fun ensureNotCancelled(requestId: Long) {
        if (isCancelled(requestId)) throw CompanionCancelledException()
    }

    /** Appends the minute-precise local time so "in 2 hours" or "tonight" resolve correctly. */
    private fun withCurrentTime(prompt: String): String {
        val now = OffsetDateTime.now(ZoneId.systemDefault()).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        return "[Context: local time ${now.toLocalDate()} ${now.toLocalTime()}]\n$prompt"
    }

    private fun systemPrompt(): String {
        val zone = ZoneId.systemDefault()
        val now = OffsetDateTime.now(zone)
        val today = now.toLocalDate()
        val dateTable = (0 until DATE_TABLE_DAYS).joinToString(", ") { offset ->
            val date = today.plusDays(offset.toLong())
            "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} $date"
        }
        // Only day-level facts here: the system prompt (and the tool list after it) must stay
        // byte-identical between calls so local servers can reuse their prompt cache. The exact
        // time travels with each user message instead (see withCurrentTime).
        return """
            You are Daymark Companion, a concise assistant with full access to the user's Daymark planner.
            Today: $today (UTC offset ${now.offset})
            Each user message starts with "[Context: local time ...]". Use it only to resolve words like "now", "tonight" or "in 2 hours"; never reply to it or mention it.
            Timezone ID: ${zone.id}
            Day of week: ${today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}
            Local date table for the next $DATE_TABLE_DAYS days: $dateTable
        """.trimIndent() + "\n" + ASSISTANT_RULES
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
        var trimmed = text.trim()
        // Qwen3 with thinking disabled can still emit a lone closing tag before the answer.
        if (!trimmed.contains("<think>") && trimmed.contains("</think>")) {
            trimmed = trimmed.substringAfterLast("</think>").trim()
        }
        if (!trimmed.contains("<think>")) return trimmed
        val stripped = THINK_BLOCK_PATTERN.replace(trimmed, "").trim()
        return stripped.ifBlank { trimmed }
    }

    private fun parseToolCalls(message: JSONObject, content: String): List<ParsedToolCall> {
        val responseCalls = message.optJSONArray("tool_calls")
        if (responseCalls != null && responseCalls.length() > 0) {
            return (0 until responseCalls.length()).mapNotNull { index ->
                val call = responseCalls.optJSONObject(index) ?: return@mapNotNull null
                val function = call.optJSONObject("function") ?: return@mapNotNull null
                val name = function.optString("name").trim()
                val arguments = normalizeRawArguments(function.opt("arguments"))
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
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            val name = parsed?.optString("name")?.trim().orEmpty()
            val arguments = normalizeRawArguments(parsed?.opt("arguments"))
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

    private fun normalizeRawArguments(rawArguments: Any?): String = when (rawArguments) {
        is JSONObject -> rawArguments.toString()
        is String -> rawArguments.trim().ifBlank { "{}" }
        else -> "{}"
    }

    private fun parseToolArguments(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return JSONObject()
        return try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            null
        }
    }

    private fun stripNullFields(source: JSONObject): JSONObject {
        val cleaned = JSONObject()
        val keys = source.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!source.isNull(key)) {
                cleaned.put(key, source.get(key))
            }
        }
        return cleaned
    }

    private fun stripCodeFence(value: String): String {
        if (!value.startsWith("```")) return value
        val firstNewline = value.indexOf('\n')
        if (firstNewline < 0) return value
        val withoutStart = value.substring(firstNewline + 1)
        val endFence = withoutStart.lastIndexOf("```")
        return (if (endFence >= 0) withoutStart.substring(0, endFence) else withoutStart).trim()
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
        val parseError: String? = null,
        val extraContent: JSONObject? = null
    )

    companion object {
        private const val CONNECT_TIMEOUT_MILLIS = 10_000
        private const val MODEL_TIMEOUT_MILLIS = 15_000
        private const val CHAT_TIMEOUT_MILLIS = 120_000
        private const val LOCAL_CHAT_TIMEOUT_MILLIS = 300_000
        private const val MAX_RESPONSE_BYTES = 2_000_000
        private const val MAX_TOOL_ROUNDS = 6
        private const val MAX_CONVERSATION_TURNS = 8
        private const val MAX_TOKENS = 1024
        private const val TEMPERATURE = 0.3
        private const val DATE_TABLE_DAYS = 14
        private const val MAX_MODEL_PREVIEW = 8
        /** The everyday tools: overview/search, tasks, events, deadlines, notes, reminders, undo. */
        internal val COMPACT_LOCAL_TOOLS = setOf(
            "get_overview", "search_all", "get_agenda",
            "list_tasks", "add_task", "update_task", "complete_task", "delete_task",
            "add_event", "delete_event", "add_deadline",
            "create_note", "update_note", "delete_note",
            "add_reminder", "undo_last_action"
        )
        /** Kept in step with Daymark's DaymarkAssistantRules. */
        private val ASSISTANT_RULES = """
            Dates: pick dates from the table above and pass them as YYYY-MM-DD; times as 24-hour HH:mm in the user's timezone.
            Finding things: call get_overview for today, get_agenda for a date range, and search_all or the list_* tools to find an item before editing it. Only ask which item when a tool returns AMBIGUOUS.
            Filing things: put each request where it belongs - a timed commitment with others is an event, something due by a date is a deadline, an action is a task (file it under a project, goal, or course when the user names one), information is a note. Use recurrence and reminderMinutesBefore when the user says so.
            Confirmations: delete_* tools and bulk edits of repeating tasks return CONFIRMATION_REQUIRED. When that happens, tell the user in one short sentence what will happen and that they can confirm with the button shown. Do not call the tool again and do not claim it happened.
            Truthfulness: never say something was created, changed, or deleted unless that tool's result has ok=true. If a result includes warnings, mention them in a few words.
            Style: reply briefly in plain sentences or short bullet items; never show raw JSON or IDs unless asked.
        """.trimIndent()
        private val TOOL_CALL_PATTERN = Regex("<tool_call>\\s*(.*?)\\s*</tool_call>", RegexOption.DOT_MATCHES_ALL)
        private val THINK_BLOCK_PATTERN = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    }
}
