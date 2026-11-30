package com.daymark.app.notifications

import com.daymark.app.DaymarkApplication
import com.daymark.app.data.TaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** MCP JSON-RPC methods and Daymark task tools, independent of the HTTP socket lifecycle. */
internal class McpRequestHandler(private val app: DaymarkApplication) {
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
        val arguments = params.optJSONObject("arguments") ?: JSONObject()
        val result = when (params.optString("name")) {
            TOOL_LIST_TASKS -> listTasks()
            TOOL_CREATE_TASK -> {
                if (arguments.optString("title").isBlank()) return error(id, INVALID_PARAMS, "title is required")
                createTask(arguments)
            }
            TOOL_COMPLETE_TASK -> {
                if (arguments.optString("taskId").isBlank()) return error(id, INVALID_PARAMS, "taskId is required")
                completeTask(arguments)
            }
            else -> return error(id, INVALID_PARAMS, "Unknown Daymark tool")
        }
        return McpResponse(200, JSONObject().put("jsonrpc", JSON_RPC_VERSION).put("id", id).put("result", result).toString())
    }

    private suspend fun listTasks(): JSONObject {
        val tasks = withContext(Dispatchers.IO) {
            app.database.taskDao().getOpenForAgent(MAX_LISTED_TASKS)
        }
        val lines = tasks.joinToString("\n") { task ->
            "${task.id}\t${task.status}\t${task.priority}\t${task.dueEpochDay ?: "unscheduled"}\t${task.title}"
        }
        return toolResult(lines)
    }

    private suspend fun createTask(arguments: JSONObject): JSONObject {
        val title = arguments.optString("title").trim()

        val task = TaskEntity(
            title = title,
            description = arguments.optString("description"),
            priority = arguments.optString("priority", "NORMAL").uppercase()
                .takeIf { it in PRIORITIES } ?: "NORMAL",
            dueEpochDay = arguments.longOrNull("dueEpochDay"),
            dueMinuteOfDay = arguments.intOrNull("dueMinuteOfDay")?.coerceIn(0, MINUTES_PER_DAY - 1)
        )
        val reminderOffsets = arguments.optJSONArray("reminderOffsetsMinutes").toNonNegativeIntSet()
        withContext(Dispatchers.IO) {
            app.repository.saveTask(task, reminderOffsets = reminderOffsets)
            ReminderScheduler(app).rescheduleAll()
        }
        val reminderDescription = if (reminderOffsets.isEmpty()) "no reminders"
        else "reminders at ${reminderOffsets.sortedDescending().joinToString()} minutes before due"
        return toolResult("Created task ${task.id}: ${task.title} ($reminderDescription)")
    }

    private suspend fun completeTask(arguments: JSONObject): JSONObject {
        val taskId = arguments.optString("taskId").trim()
        withContext(Dispatchers.IO) {
            app.repository.completeTask(taskId)
            ReminderScheduler(app).rescheduleAll()
        }
        return toolResult("Completed task $taskId")
    }

    private fun tools() = JSONArray()
        .put(tool(TOOL_LIST_TASKS, "List active Daymark tasks.", emptySchema()))
        .put(tool(TOOL_CREATE_TASK, "Create a task. dueEpochDay is a local date as epoch day; dueMinuteOfDay is 0 to 1439.", createTaskSchema()))
        .put(tool(TOOL_COMPLETE_TASK, "Mark a Daymark task complete.", objectSchema("taskId", "string")))

    private fun createTaskSchema() = JSONObject()
        .put("type", "object")
        .put("required", JSONArray().put("title"))
        .put("properties", JSONObject()
            .put("title", stringSchema())
            .put("description", stringSchema())
            .put("priority", JSONObject().put("type", "string").put("enum", JSONArray(PRIORITIES)))
            .put("dueEpochDay", integerSchema())
            .put("dueMinuteOfDay", integerSchema())
            .put("reminderOffsetsMinutes", JSONObject().put("type", "array").put("items", integerSchema())))

    private fun emptySchema() = JSONObject().put("type", "object")

    private fun objectSchema(name: String, type: String) = JSONObject()
        .put("type", "object")
        .put("required", JSONArray().put(name))
        .put("properties", JSONObject().put(name, JSONObject().put("type", type)))

    private fun stringSchema() = JSONObject().put("type", "string")
    private fun integerSchema() = JSONObject().put("type", "integer")

    private fun tool(name: String, description: String, schema: JSONObject) = JSONObject()
        .put("name", name)
        .put("description", description)
        .put("inputSchema", schema)

    private fun toolResult(text: String) = JSONObject()
        .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))

    private fun error(id: Any?, code: Int, message: String) = McpResponse(
        200,
        JSONObject().put("jsonrpc", JSON_RPC_VERSION).put("id", id)
            .put("error", JSONObject().put("code", code).put("message", message)).toString()
    )

    private fun JSONArray?.toNonNegativeIntSet(): Set<Int> = buildSet {
        if (this@toNonNegativeIntSet == null) return@buildSet
        repeat(this@toNonNegativeIntSet.length()) { index ->
            this@toNonNegativeIntSet!!.optInt(index, INVALID_OFFSET).takeIf { it >= 0 }?.let(::add)
        }
    }

    private fun JSONObject.longOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun JSONObject.intOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    companion object {
        private const val PROTOCOL_VERSION = "2025-03-26"
        private const val SERVER_VERSION = "1.0.0"
        private const val JSON_RPC_VERSION = "2.0"
        private const val TOOL_LIST_TASKS = "daymark_list_tasks"
        private const val TOOL_CREATE_TASK = "daymark_create_task"
        private const val TOOL_COMPLETE_TASK = "daymark_complete_task"
        private const val MAX_LISTED_TASKS = 250
        private const val MINUTES_PER_DAY = 1440
        private const val INVALID_OFFSET = -1
        private const val METHOD_NOT_FOUND = -32601
        private const val INVALID_PARAMS = -32602
        private val PRIORITIES = setOf("LOW", "NORMAL", "HIGH", "CRITICAL")
    }
}

internal data class McpResponse(val status: Int, val body: String)
