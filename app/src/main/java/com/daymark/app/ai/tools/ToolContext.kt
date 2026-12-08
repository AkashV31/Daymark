package com.daymark.app.ai.tools

import android.content.Context
import com.daymark.app.data.CourseEntity
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import com.daymark.app.data.GoalEntity
import com.daymark.app.data.NoteEntity
import com.daymark.app.data.ProjectEntity
import com.daymark.app.data.TaskEntity
import com.daymark.app.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/** Shared plumbing for the tool groups: data access, lookups, JSON shaping, confirmation. */
internal class ToolContext(
    val context: Context,
    val database: DaymarkDatabase,
    val repository: DaymarkRepository,
    private val rescheduler: suspend () -> ReminderScheduler.ScheduleSummary,
    val actions: PendingActionStore
) {
    /** Serializes create-style writes so duplicate calls from a retrying model collapse. */
    val createMutex = Mutex()

    suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    suspend fun reschedule(): ReminderScheduler.ScheduleSummary = rescheduler()

    fun today(): LocalDate = LocalDate.now()

    // ---- Lookups -------------------------------------------------------------------------

    suspend fun resolveTask(
        args: ToolArgs,
        filter: (TaskEntity) -> Boolean = { !it.archived },
        idKey: String = "taskId",
        queryKey: String = "titleQuery",
        label: String = "task"
    ): TaskEntity = resolve(
        items = io { database.taskDao().getAll() }.filter(filter),
        id = args.text(idKey),
        query = args.text(queryKey),
        label = label,
        idOf = TaskEntity::id,
        titleOf = TaskEntity::title,
        describe = { taskJson(it) }
    )

    suspend fun resolveEvent(args: ToolArgs): EventEntity = resolve(
        io { database.eventDao().getActive() }, args.text("eventId"), args.text("titleQuery"), "event",
        EventEntity::id, EventEntity::title
    ) { eventJson(it) }

    suspend fun resolveDeadline(args: ToolArgs, includeCompleted: Boolean = true): DeadlineEntity = resolve(
        io { database.deadlineDao().getActive() }.filter { includeCompleted || it.status != STATUS_COMPLETED },
        args.text("deadlineId"), args.text("titleQuery"), "deadline",
        DeadlineEntity::id, DeadlineEntity::title
    ) { deadlineJson(it) }

    suspend fun resolveNote(args: ToolArgs): NoteEntity = resolve(
        io { database.noteDao().getAll() }.filter { !it.archived }, args.text("noteId"), args.text("titleQuery"), "note",
        NoteEntity::id, ::noteTitle
    ) { noteJson(it, includeContent = false) }

    suspend fun resolveGoal(args: ToolArgs, idKey: String = "goalId", queryKey: String = "titleQuery"): GoalEntity = resolve(
        io { database.goalDao().getAll() }.filter { it.status != STATUS_ARCHIVED }, args.text(idKey), args.text(queryKey), "goal",
        GoalEntity::id, GoalEntity::title
    ) { goalJson(it) }

    suspend fun resolveProject(args: ToolArgs, idKey: String = "projectId", queryKey: String = "titleQuery"): ProjectEntity = resolve(
        io { database.projectDao().getAll() }.filter { it.status != STATUS_ARCHIVED }, args.text(idKey), args.text(queryKey), "project",
        ProjectEntity::id, ProjectEntity::title
    ) { projectJson(it) }

    suspend fun resolveCourse(args: ToolArgs, idKey: String = "courseId", queryKey: String = "titleQuery"): CourseEntity = resolve(
        io { database.courseDao().getAll() }, args.text(idKey), args.text(queryKey), "course",
        CourseEntity::id, CourseEntity::title
    ) { courseJson(it) }

    /**
     * Resolves an optional link parameter ("project", "goal", "course") that holds a name or ID.
     * Returns [Link.Unchanged] when absent, [Link.Clear] for an empty string, else the resolved ID.
     */
    suspend fun resolveLink(args: ToolArgs, key: String): Link {
        if (!args.has(key)) return Link.Unchanged
        val value = args.string(key)?.trim().orEmpty()
        if (value.isEmpty() || value.equals("none", ignoreCase = true)) return Link.Clear
        val single = ToolArgs(buildJsonObject { put("ref", value) })
        val id = when (key) {
            "project" -> resolveProject(single, idKey = "ref", queryKey = "none").id
            "goal" -> resolveGoal(single, idKey = "ref", queryKey = "none").id
            "course" -> resolveCourse(single, idKey = "ref", queryKey = "none").id
            else -> error("Unsupported link $key")
        }
        return Link.To(id)
    }

    /**
     * Like [resolveLink] for new items: an unmatched name is skipped (noted in [warnings]) rather
     * than failing the whole call. Ambiguous names still fail so the model asks which one.
     */
    suspend fun resolveLinkOrSkip(args: ToolArgs, key: String, warnings: MutableList<String>): String? = try {
        (resolveLink(args, key) as? Link.To)?.id
    } catch (failure: ToolFailure) {
        if (failure.result.errorCode != "NOT_FOUND") throw failure
        warnings += "No $key named \"${args.string(key)?.trim()}\" exists, so the task was saved without one."
        null
    }

    sealed interface Link {
        data object Unchanged : Link
        data object Clear : Link
        data class To(val id: String) : Link

        fun applyTo(current: String?): String? = when (this) {
            Unchanged -> current
            Clear -> null
            is To -> id
        }
    }

    private fun <T> resolve(
        items: List<T>,
        id: String?,
        query: String?,
        label: String,
        idOf: (T) -> String,
        titleOf: (T) -> String,
        describe: (T) -> JsonObject
    ): T {
        if (id.isNullOrBlank() && query.isNullOrBlank()) {
            invalidArgument("${label}Id/titleQuery", "identify the $label by ID or by words from its title.")
        }
        return when (val resolution = resolveByIdOrTitle(items, id, query, idOf, titleOf)) {
            is Resolution.Found -> resolution.item
            is Resolution.Ambiguous -> throw ToolFailure(
                ToolResult.failure(
                    "AMBIGUOUS",
                    "More than one $label matched; nothing was changed. Ask which one, then retry with its ID.",
                    mapOf("candidates" to JsonArray(resolution.candidates.take(MAX_CANDIDATES).map(describe)))
                )
            )
            Resolution.NotFound -> throw ToolFailure(
                ToolResult.failure("NOT_FOUND", "No $label matched \"${query ?: id}\".")
            )
        }
    }

    // ---- Confirmation & undo ---------------------------------------------------------------

    /**
     * Parks [action] until confirm_action is called with the returned ID. The action's own
     * result is returned to whoever confirms.
     */
    fun requireConfirmation(summary: String, action: suspend () -> ToolResult): ToolResult {
        val pending = actions.put(summary, action)
        return ToolResult.failure(
            "CONFIRMATION_REQUIRED",
            "Nothing has changed yet. The user must confirm: $summary",
            mapOf(
                "confirmationId" to JsonPrimitive(pending.id),
                "summary" to JsonPrimitive(summary)
            )
        )
    }

    // ---- JSON shaping ----------------------------------------------------------------------

    fun taskJson(task: TaskEntity, extra: Map<String, JsonElement> = emptyMap()): JsonObject = buildJsonObject {
        put("id", task.id)
        put("title", task.title)
        put("status", task.status)
        put("priority", task.priority)
        task.dueEpochDay?.let { put("date", LocalDate.ofEpochDay(it).toString()) }
        task.dueMinuteOfDay?.let { put("time", formatMinute(it)) }
        if (task.category.isNotBlank()) put("category", task.category)
        if (task.seriesId != null) put("recurring", true)
        extra.forEach { (key, value) -> put(key, value) }
    }

    fun eventJson(event: EventEntity): JsonObject = buildJsonObject {
        put("id", event.id)
        put("title", event.title)
        put("date", LocalDate.ofEpochDay(event.startEpochDay).toString())
        if (event.isAllDay) put("allDay", true) else event.startMinuteOfDay?.let { put("startTime", formatMinute(it)) }
        event.endEpochDay?.takeIf { it != event.startEpochDay }?.let { put("endDate", LocalDate.ofEpochDay(it).toString()) }
        if (!event.isAllDay) event.endMinuteOfDay?.let { put("endTime", formatMinute(it)) }
        if (event.category.isNotBlank()) put("category", event.category)
    }

    fun deadlineJson(deadline: DeadlineEntity): JsonObject = buildJsonObject {
        put("id", deadline.id)
        put("title", deadline.title)
        put("date", LocalDate.ofEpochDay(deadline.dueEpochDay).toString())
        deadline.dueMinuteOfDay?.let { put("time", formatMinute(it)) }
        put("status", deadline.status)
    }

    fun noteTitle(note: NoteEntity): String = note.title.ifBlank { note.content.lineSequence().firstOrNull().orEmpty().take(60) }

    fun noteJson(note: NoteEntity, includeContent: Boolean = true): JsonObject = buildJsonObject {
        put("id", note.id)
        put("title", noteTitle(note))
        if (note.isPinned) put("pinned", true)
        if (includeContent) put("content", note.content.take(MAX_NOTE_CONTENT))
    }

    fun goalJson(goal: GoalEntity): JsonObject = buildJsonObject {
        put("id", goal.id)
        put("title", goal.title)
        put("progress", goal.progress)
        put("status", goal.status)
        goal.targetEpochDay?.let { put("targetDate", LocalDate.ofEpochDay(it).toString()) }
    }

    fun projectJson(project: ProjectEntity): JsonObject = buildJsonObject {
        put("id", project.id)
        put("title", project.title)
        put("status", project.status)
        project.targetEpochDay?.let { put("targetDate", LocalDate.ofEpochDay(it).toString()) }
    }

    fun courseJson(course: CourseEntity): JsonObject = buildJsonObject {
        put("id", course.id)
        put("title", course.title)
        put("progress", course.progress)
        if (course.platform.isNotBlank()) put("platform", course.platform)
        course.targetEpochDay?.let { put("targetDate", LocalDate.ofEpochDay(it).toString()) }
    }

    fun <T> jsonList(items: List<T>, transform: (T) -> JsonObject): JsonArray = buildJsonArray {
        items.forEach { add(transform(it)) }
    }

    companion object {
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_ARCHIVED = "ARCHIVED"
        val CLOSED_TASK_STATUSES = setOf("COMPLETED", "SKIPPED")
        const val MAX_CANDIDATES = 5
        const val MAX_NOTE_CONTENT = 2_000
        const val DEFAULT_LIST_LIMIT = 20
        const val MAX_LIST_LIMIT = 50
        val PRIORITIES = listOf("LOW", "NORMAL", "HIGH", "CRITICAL")
    }
}

internal fun TaskEntity.isOpen(): Boolean = !archived && status !in ToolContext.CLOSED_TASK_STATUSES
