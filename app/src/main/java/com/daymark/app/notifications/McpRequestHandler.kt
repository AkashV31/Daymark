package com.daymark.app.notifications

import com.daymark.app.DaymarkApplication
import com.daymark.app.data.TaskEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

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
                val title = arguments.stringValue("title")?.trim()
                if (title.isNullOrBlank()) return error(id, INVALID_PARAMS, "title is required")
                if (arguments.has("description") && !arguments.isNull("description") &&
                    arguments.stringValue("description") == null
                ) return error(id, INVALID_PARAMS, "description must be a string")
                val priority = arguments.stringValue("priority")?.uppercase() ?: "NORMAL"
                if (arguments.has("priority") && !arguments.isNull("priority") &&
                    arguments.stringValue("priority") == null
                ) return error(id, INVALID_PARAMS, "priority must be a string")
                if (priority !in PRIORITIES) return error(id, INVALID_PARAMS, "priority is not supported")
                val dueEpochDay = arguments.longValue("dueEpochDay")
                if (arguments.has("dueEpochDay") && !arguments.isNull("dueEpochDay") && dueEpochDay == null) {
                    return error(id, INVALID_PARAMS, "dueEpochDay must be an integer")
                }
                if (dueEpochDay != null && dueEpochDay !in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()) {
                    return error(id, INVALID_PARAMS, "dueEpochDay is outside the supported date range")
                }
                val dueMinuteOfDay = arguments.intValue("dueMinuteOfDay")
                if (arguments.has("dueMinuteOfDay") && !arguments.isNull("dueMinuteOfDay") &&
                    (dueMinuteOfDay == null || dueMinuteOfDay !in 0 until MINUTES_PER_DAY)
                ) return error(id, INVALID_PARAMS, "dueMinuteOfDay must be between 0 and 1439")
                val reminderOffsets = arguments.nonNegativeIntArray("reminderOffsetsMinutes")
                if (arguments.has("reminderOffsetsMinutes") && !arguments.isNull("reminderOffsetsMinutes") &&
                    reminderOffsets == null
                ) return error(id, INVALID_PARAMS, "reminderOffsetsMinutes must contain non-negative integers")
                createTask(
                    title = title,
                    description = arguments.stringValue("description").orEmpty(),
                    priority = priority,
                    dueEpochDay = dueEpochDay,
                    dueMinuteOfDay = dueMinuteOfDay,
                    reminderOffsets = reminderOffsets.orEmpty()
                )
            }
            TOOL_COMPLETE_TASK -> {
                val taskId = arguments.stringValue("taskId")?.trim()
                if (taskId.isNullOrBlank()) return error(id, INVALID_PARAMS, "taskId is required")
                val task = withContext(Dispatchers.IO) { app.repository.getTask(taskId) }
                    ?: return error(id, INVALID_PARAMS, "Task not found")
                if (task.archived) return error(id, INVALID_PARAMS, "Task not found")
                completeTask(taskId)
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

    private suspend fun createTask(
        title: String,
        description: String,
        priority: String,
        dueEpochDay: Long?,
        dueMinuteOfDay: Int?,
        reminderOffsets: Set<Int>
    ): JSONObject {
        val task = TaskEntity(
            title = title,
            description = description,
            priority = priority,
            dueEpochDay = dueEpochDay,
            dueMinuteOfDay = dueMinuteOfDay
        )
        withContext(Dispatchers.IO) {
            app.repository.saveTask(task, reminderOffsets = reminderOffsets)
            ReminderScheduler(app).rescheduleAll()
        }
        val reminderDescription = if (reminderOffsets.isEmpty()) "no reminders"
        else "reminders at ${reminderOffsets.sortedDescending().joinToString()} minutes before due"
        return toolResult("Created task ${task.id}: ${task.title} ($reminderDescription)")
    }

    private suspend fun completeTask(taskId: String): JSONObject {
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
            .put("dueMinuteOfDay", integerSchema().put("minimum", 0).put("maximum", MINUTES_PER_DAY - 1))
            .put("reminderOffsetsMinutes", JSONObject().put("type", "array").put("items", integerSchema().put("minimum", 0))))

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

    private fun JSONObject.stringValue(key: String): String? = opt(key) as? String

    private fun JSONObject.longValue(key: String): Long? = when (val value = opt(key)) {
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }

    private fun JSONObject.intValue(key: String): Int? = when (val value = opt(key)) {
        is Int -> value
        is Long -> value.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()
        else -> null
    }

    private fun JSONObject.nonNegativeIntArray(key: String): Set<Int>? {
        if (!has(key) || isNull(key)) return emptySet()
        val values = optJSONArray(key) ?: return null
        val parsed = linkedSetOf<Int>()
        for (index in 0 until values.length()) {
            val value = when (val item = values.opt(index)) {
                is Int -> item
                is Long -> item.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()
                else -> null
            } ?: return null
            if (value < 0) return null
            parsed += value
        }
        return parsed
    }

    companion object {
        private const val PROTOCOL_VERSION = "2025-03-26"
        private const val SERVER_VERSION = "1.0.0"
        private const val JSON_RPC_VERSION = "2.0"
        private const val TOOL_LIST_TASKS = "daymark_list_tasks"
        private const val TOOL_CREATE_TASK = "daymark_create_task"
        private const val TOOL_COMPLETE_TASK = "daymark_complete_task"
        private const val MAX_LISTED_TASKS = 250
        private const val MINUTES_PER_DAY = 1440
        private const val METHOD_NOT_FOUND = -32601
        private const val INVALID_PARAMS = -32602
        private val PRIORITIES = setOf("LOW", "NORMAL", "HIGH", "CRITICAL")
    }
}

internal data class McpResponse(val status: Int, val body: String)
