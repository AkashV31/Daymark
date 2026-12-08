package com.daymark.app.ai.tools

import android.content.Context
import android.util.Log
import com.daymark.app.DaymarkApplication
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.notifications.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The one tool surface shared by the in-app assistant, the companion bridge provider, and the
 * MCP server. Obtain it from [DaymarkApplication.toolRegistry]: confirmation and undo state,
 * and duplicate suppression, only work when every caller shares a single instance.
 */
class DaymarkToolRegistry(
    context: Context,
    database: DaymarkDatabase,
    repository: DaymarkRepository,
    rescheduler: suspend () -> ReminderScheduler.ScheduleSummary
) {
    constructor(app: DaymarkApplication) : this(
        context = app,
        database = app.database,
        repository = app.repository,
        rescheduler = { ReminderScheduler(app).rescheduleAll() }
    )

    private val actions = PendingActionStore()
    private val toolContext = ToolContext(context.applicationContext, database, repository, rescheduler, actions)
    private val toolDefinitions: List<DaymarkToolDefinition> by lazy {
        overviewTools(toolContext) +
            taskTools(toolContext) +
            scheduleTools(toolContext) +
            noteTools(toolContext) +
            planningTools(toolContext) +
            safetyTools()
    }
    private val byName: Map<String, DaymarkToolDefinition> by lazy { toolDefinitions.associateBy { it.name } }

    fun definitions(): List<DaymarkToolDefinition> = toolDefinitions

    /** Tools an AI model may see; user-only confirmation tools are excluded. */
    fun modelDefinitions(): List<DaymarkToolDefinition> = toolDefinitions.filter { it.name !in UserOnlyTools.names }

    fun definition(name: String): DaymarkToolDefinition? = byName[name]

    suspend fun execute(name: String, arguments: JsonObject): ToolResult {
        val definition = byName[name]
            ?: return ToolResult.failure("UNKNOWN_TOOL", "No tool named '$name' is available.")
        return try {
            definition.execute(ToolArgs(arguments))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ToolFailure) {
            failure.result
        } catch (invalid: IllegalArgumentException) {
            ToolResult.failure("INVALID_ARGUMENT", invalid.message ?: "Invalid arguments.")
        } catch (error: Exception) {
            Log.e(TAG, "Tool $name failed.", error)
            ToolResult.failure("INTERNAL", "Daymark could not complete $name.")
        }
    }

    private fun safetyTools(): List<DaymarkToolDefinition> = listOf(
        DaymarkToolDefinition(
            name = UserOnlyTools.CONFIRM_ACTION,
            description = "Carry out an action that returned CONFIRMATION_REQUIRED. Only call this after the user has explicitly approved that exact action.",
            parameters = listOf(ToolParameter("confirmationId", "string", "ID from the CONFIRMATION_REQUIRED result.", required = true))
        ) { args ->
            val pending = actions.take(args.requireText("confirmationId"))
                ?: return@DaymarkToolDefinition ToolResult.failure(
                    "EXPIRED",
                    "That confirmation is unknown, already used, or older than 10 minutes. Ask again."
                )
            val result = try {
                pending.action()
            } catch (failure: ToolFailure) {
                failure.result
            }
            ToolResult(JsonObject(result.json + ("confirmed" to JsonPrimitive(pending.summary))))
        },
        DaymarkToolDefinition(
            name = UserOnlyTools.CANCEL_ACTION,
            description = "Discard an action that returned CONFIRMATION_REQUIRED.",
            parameters = listOf(ToolParameter("confirmationId", "string", "ID from the CONFIRMATION_REQUIRED result.", required = true))
        ) { args ->
            actions.discard(args.requireText("confirmationId"))
            ToolResult.success(mapOf("message" to JsonPrimitive("Cancelled; nothing was changed.")))
        },
        DaymarkToolDefinition(
            name = "undo_last_action",
            description = "Undo the most recent delete made through these tools (within 10 minutes).",
            parameters = emptyList()
        ) {
            val undo = actions.popUndo()
                ?: return@DaymarkToolDefinition ToolResult.failure("NOTHING_TO_UNDO", "There is no recent delete to undo.")
            undo.restore()
            ToolResult.success(mapOf("undone" to JsonPrimitive(undo.summary)))
        }
    )

    private companion object {
        const val TAG = "DaymarkTools"
    }
}
