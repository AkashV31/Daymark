package com.daymark.app.ai.tools

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.data.RecurringDeleteScope
import com.daymark.app.data.SubTaskEntity
import com.daymark.app.data.TaskEntity
import com.daymark.app.domain.RecurrenceEngine
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val RECURRENCE_VALUES = listOf(
    RecurrenceEngine.NONE, RecurrenceEngine.DAILY, RecurrenceEngine.WEEKDAYS,
    RecurrenceEngine.WEEKLY, RecurrenceEngine.MONTHLY
)
private val SCOPES = listOf("THIS", "FUTURE", "ALL")
private val LIST_STATUSES = listOf("OPEN", "TODAY", "OVERDUE", "UPCOMING", "ANYTIME", "COMPLETED", "ALL")
private const val MAX_REMINDER_OFFSET = 60 * 24 * 14
private const val DEDUPE_WINDOW_MILLIS = 60_000L

private val TASK_REF = listOf(
    ToolParameter("taskId", "string", "Task ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the task title (when no ID).")
)
private val SCHEDULE_PARAMS = listOf(
    ToolParameter("dueDate", "string", "Local date YYYY-MM-DD."),
    ToolParameter("dueTime", "string", "Local time HH:mm (needs dueDate)."),
    ToolParameter("reminderMinutesBefore", "array", "Reminders, in minutes before the due time (0 = at due time). Needs dueDate.", itemType = "integer")
)
private val RECURRENCE_PARAMS = listOf(
    ToolParameter("recurrence", "string", "Repeat pattern. Needs dueDate.", enumValues = RECURRENCE_VALUES),
    ToolParameter("repeatEvery", "integer", "Repeat interval, e.g. 2 = every 2 weeks. Default 1."),
    ToolParameter("repeatDays", "array", "For WEEKLY: weekdays like [\"MON\",\"WED\"]. Defaults to the due date's weekday."),
    ToolParameter("repeatUntil", "string", "Last date YYYY-MM-DD for the repeat."),
    ToolParameter("repeatCount", "integer", "Total number of occurrences.")
)
private val LINK_PARAMS = listOf(
    ToolParameter("project", "string", "Project name or ID to file this under (\"\" to unlink)."),
    ToolParameter("goal", "string", "Goal name or ID to link (\"\" to unlink)."),
    ToolParameter("course", "string", "Course name or ID to link (\"\" to unlink).")
)

internal fun taskTools(ctx: ToolContext): List<DaymarkToolDefinition> = listOf(
    DaymarkToolDefinition(
        name = "add_task",
        description = "Create a task. Can schedule it, repeat it, add reminders and a checklist, and file it under a project, goal, or course.",
        parameters = listOf(
            ToolParameter("title", "string", "Task title.", required = true),
            ToolParameter("description", "string", "Details."),
            ToolParameter("priority", "string", "Priority.", enumValues = ToolContext.PRIORITIES),
            ToolParameter("category", "string", "Free-form category label."),
            ToolParameter("estimateMinutes", "integer", "Estimated duration in minutes."),
            ToolParameter("subtasks", "array", "Checklist item titles.")
        ) + SCHEDULE_PARAMS + RECURRENCE_PARAMS + LINK_PARAMS
    ) { args -> addTask(ctx, args) },
    DaymarkToolDefinition(
        name = "update_task",
        description = "Edit or reschedule a task. Only the fields you pass change. For a repeating task, scope chooses which occurrences change.",
        parameters = TASK_REF + listOf(
            ToolParameter("title", "string", "New title."),
            ToolParameter("description", "string", "New details."),
            ToolParameter("priority", "string", "Priority.", enumValues = ToolContext.PRIORITIES),
            ToolParameter("category", "string", "Category label."),
            ToolParameter("estimateMinutes", "integer", "Estimated minutes."),
            ToolParameter("notes", "string", "Private notes."),
            ToolParameter("clearDate", "boolean", "Remove the due date and time."),
            ToolParameter("clearTime", "boolean", "Keep the date but remove the time."),
            ToolParameter("scope", "string", "For repeating tasks: THIS occurrence, FUTURE ones, or ALL. Default THIS.", enumValues = SCOPES)
        ) + SCHEDULE_PARAMS + RECURRENCE_PARAMS + LINK_PARAMS
    ) { args -> updateTask(ctx, args) },
    DaymarkToolDefinition(
        name = "list_tasks",
        description = "List tasks with filters. Default: open tasks, soonest first.",
        parameters = listOf(
            ToolParameter("status", "string", "Which tasks. Default OPEN.", enumValues = LIST_STATUSES),
            ToolParameter("fromDate", "string", "Due on/after YYYY-MM-DD."),
            ToolParameter("toDate", "string", "Due on/before YYYY-MM-DD."),
            ToolParameter("project", "string", "Only this project (name or ID)."),
            ToolParameter("goal", "string", "Only this goal (name or ID)."),
            ToolParameter("course", "string", "Only this course (name or ID)."),
            ToolParameter("query", "string", "Words in the title, description, or category."),
            ToolParameter("limit", "integer", "Max results, 1-50. Default 20.")
        )
    ) { args -> listTasks(ctx, args) },
    DaymarkToolDefinition(
        name = "get_task",
        description = "Full details of one task: checklist, reminders, repeat rule, and links.",
        parameters = TASK_REF
    ) { args -> getTask(ctx, args) },
    DaymarkToolDefinition(
        name = "complete_task",
        description = "Mark one open task done. Repeating tasks roll to their next occurrence.",
        parameters = TASK_REF
    ) { args -> completeTask(ctx, args) },
    DaymarkToolDefinition(
        name = "uncomplete_task",
        description = "Reopen a completed task.",
        parameters = TASK_REF
    ) { args -> uncompleteTask(ctx, args) },
    DaymarkToolDefinition(
        name = "add_subtask",
        description = "Add checklist items to a task.",
        parameters = TASK_REF + ToolParameter("subtasks", "array", "Checklist item titles.", required = true)
    ) { args -> addSubtasks(ctx, args) },
    DaymarkToolDefinition(
        name = "complete_subtask",
        description = "Tick (or untick) a checklist item on a task.",
        parameters = TASK_REF + listOf(
            ToolParameter("subtask", "string", "Words from the checklist item, or its ID.", required = true),
            ToolParameter("done", "boolean", "false to untick. Default true.")
        )
    ) { args -> completeSubtask(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_task",
        description = "Delete a task (needs the user's confirmation; can be undone). For repeating tasks, scope chooses which occurrences.",
        parameters = TASK_REF + ToolParameter("scope", "string", "For repeating tasks. Default THIS.", enumValues = SCOPES)
    ) { args -> deleteTask(ctx, args) },
    DaymarkToolDefinition(
        name = "add_reminder",
        description = "Quick reminder: creates a task that alerts at an exact future local date and time.",
        parameters = listOf(
            ToolParameter("title", "string", "What to be reminded about.", required = true),
            ToolParameter("date", "string", "Local date YYYY-MM-DD.", required = true),
            ToolParameter("time", "string", "Local time HH:mm.", required = true)
        )
    ) { args -> addReminder(ctx, args) }
)

// ---- Parsing helpers ----------------------------------------------------------------------

private data class Recurrence(
    val frequency: String,
    val interval: Int = 1,
    val weekdaysMask: Int = 0,
    val endEpochDay: Long? = null,
    val occurrenceLimit: Int? = null
) {
    companion object {
        val NONE = Recurrence(RecurrenceEngine.NONE)
    }
}

/** Null when the caller supplied no recurrence fields at all. */
private fun parseRecurrence(args: ToolArgs, dueDate: LocalDate?): Recurrence? {
    val days = args.weekdays("repeatDays")
    val explicit = args.enum("recurrence", RECURRENCE_VALUES)
    val touched = explicit != null || days != null || args.has("repeatEvery") ||
        args.has("repeatUntil") || args.has("repeatCount")
    if (!touched) return null
    val frequency = explicit ?: if (days != null) RecurrenceEngine.WEEKLY else invalidArgument(
        "recurrence", "say how it repeats: DAILY, WEEKDAYS, WEEKLY, or MONTHLY."
    )
    if (frequency == RecurrenceEngine.NONE) return Recurrence.NONE
    if (dueDate == null) invalidArgument("dueDate", "a repeating task needs a first due date.")
    val mask = when {
        frequency != RecurrenceEngine.WEEKLY -> 0
        !days.isNullOrEmpty() -> RecurrenceEngine.weekdaysMask(days)
        else -> RecurrenceEngine.weekdaysMask(setOf(dueDate.dayOfWeek))
    }
    val until = args.date("repeatUntil")
    if (until != null && until.isBefore(dueDate)) invalidArgument("repeatUntil", "must be on or after the due date.")
    return Recurrence(
        frequency = frequency,
        interval = args.int("repeatEvery", 1..365) ?: 1,
        weekdaysMask = mask,
        endEpochDay = until?.toEpochDay(),
        occurrenceLimit = args.int("repeatCount", 1..1000)
    )
}

private fun parseReminderOffsets(args: ToolArgs): Set<Int>? {
    val list = args.intList("reminderMinutesBefore", 0..MAX_REMINDER_OFFSET)
    val legacy = args.int("reminderOffsetMinutes", 0..MAX_REMINDER_OFFSET)
    if (list == null && legacy == null) return null
    return (list.orEmpty() + listOfNotNull(legacy)).toSet()
}

private fun editScope(scope: String): String = when (scope) {
    "FUTURE" -> "THIS_AND_FUTURE"
    "ALL" -> "ENTIRE_SERIES"
    else -> "THIS_OCCURRENCE"
}

private fun describeWhen(task: TaskEntity): String {
    val day = task.dueEpochDay ?: return ""
    val time = task.dueMinuteOfDay?.let { " ${formatMinute(it)}" }.orEmpty()
    return " (${LocalDate.ofEpochDay(day)}$time)"
}

// ---- Tools ---------------------------------------------------------------------------------

private suspend fun addTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val title = args.requireText("title")
    val dueDate = args.date("dueDate")
    val dueMinute = args.minuteOfDay("dueTime")
    if (dueMinute != null && dueDate == null) invalidArgument("dueTime", "also pass dueDate.")
    val reminders = parseReminderOffsets(args).orEmpty()
    if (reminders.isNotEmpty() && dueDate == null) invalidArgument("reminderMinutesBefore", "a reminder needs a dueDate.")
    val recurrence = parseRecurrence(args, dueDate) ?: Recurrence.NONE
    // A new task is still worth saving when a named project/goal/course doesn't exist (small
    // models often fill these with placeholders); the link is skipped and reported instead.
    val warnings = mutableListOf<String>()
    val projectId = ctx.resolveLinkOrSkip(args, "project", warnings)
    val goalId = ctx.resolveLinkOrSkip(args, "goal", warnings)
    val courseId = ctx.resolveLinkOrSkip(args, "course", warnings)

    return ctx.createMutex.withLock {
        val now = System.currentTimeMillis()
        val duplicate = ctx.io { ctx.database.taskDao().getAll() }.firstOrNull {
            it.isOpen() && it.title.normalizedTitle() == title.normalizedTitle() &&
                it.dueEpochDay == dueDate?.toEpochDay() && it.dueMinuteOfDay == dueMinute &&
                now - it.createdAtMillis in 0..DEDUPE_WINDOW_MILLIS
        }
        if (duplicate != null) {
            return@withLock ToolResult.success(
                mapOf(
                    "deduplicated" to JsonPrimitive(true),
                    "message" to JsonPrimitive("This task was already created a moment ago."),
                    "task" to ctx.taskJson(duplicate)
                )
            )
        }
        val task = TaskEntity(
            title = title,
            description = args.text("description").orEmpty(),
            priority = args.enum("priority", ToolContext.PRIORITIES) ?: "NORMAL",
            category = args.text("category").orEmpty(),
            estimatedDurationMinutes = args.int("estimateMinutes", 1..24 * 60),
            dueEpochDay = dueDate?.toEpochDay(),
            dueMinuteOfDay = dueMinute,
            projectId = projectId,
            goalId = goalId,
            courseId = courseId
        )
        val subtasks = args.stringList("subtasks").orEmpty().mapIndexed { index, subtaskTitle ->
            SubTaskEntity(taskId = task.id, title = subtaskTitle, sortOrder = index)
        }
        ctx.io {
            ctx.repository.saveTaskWithSubtasks(
                candidate = task,
                recurrenceFrequency = recurrence.frequency,
                recurrenceInterval = recurrence.interval,
                recurrenceWeekdaysMask = recurrence.weekdaysMask,
                recurrenceEndEpochDay = recurrence.endEpochDay,
                recurrenceOccurrenceLimit = recurrence.occurrenceLimit,
                reminderOffsets = reminders,
                subtasks = subtasks
            )
        }
        if (reminders.isNotEmpty()) ctx.reschedule()
        val saved = ctx.io { ctx.repository.getTask(task.id) } ?: task
        ToolResult.success(
            buildMap<String, JsonElement> {
                put("task", ctx.taskJson(saved))
                put("subtaskCount", JsonPrimitive(subtasks.size))
                put("reminderCount", JsonPrimitive(reminders.size))
                if (warnings.isNotEmpty()) put("warnings", JsonArray(warnings.map(::JsonPrimitive)))
            }
        )
    }
}

private suspend fun updateTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args)
    val scope = args.enum("scope", SCOPES) ?: "THIS"
    val clearDate = args.bool("clearDate") == true
    val clearTime = args.bool("clearTime") == true || clearDate
    val newDate = if (clearDate) null else args.date("dueDate")?.toEpochDay() ?: task.dueEpochDay
    val newMinute = if (clearTime) null else args.minuteOfDay("dueTime") ?: task.dueMinuteOfDay
    if (newMinute != null && newDate == null) invalidArgument("dueTime", "the task has no date; also pass dueDate.")

    val existingRule = task.recurrenceRuleId?.let { ctx.io { ctx.repository.recurrenceRule(it) } }
    val recurrence = parseRecurrence(args, newDate?.let(LocalDate::ofEpochDay))
        ?: existingRule?.let { Recurrence(it.frequency, it.interval, it.weekdaysMask, it.endEpochDay, it.occurrenceLimit) }
        ?: Recurrence.NONE
    if (recurrence.frequency != RecurrenceEngine.NONE && newDate == null) {
        invalidArgument("clearDate", "a repeating task must keep a due date; set recurrence to NONE first.")
    }
    val reminders = parseReminderOffsets(args)
        ?: ctx.io { ctx.repository.reminderOffsets(DaymarkRepository.OWNER_TASK, task.id) }
    if (reminders.isNotEmpty() && newDate == null) invalidArgument("reminderMinutesBefore", "a reminder needs a due date.")

    val updated = task.copy(
        title = args.text("title") ?: task.title,
        description = args.string("description") ?: task.description,
        priority = args.enum("priority", ToolContext.PRIORITIES) ?: task.priority,
        category = args.string("category")?.trim() ?: task.category,
        estimatedDurationMinutes = args.int("estimateMinutes", 1..24 * 60) ?: task.estimatedDurationMinutes,
        notes = args.string("notes") ?: task.notes,
        dueEpochDay = newDate,
        dueMinuteOfDay = newMinute,
        projectId = ctx.resolveLink(args, "project").applyTo(task.projectId),
        goalId = ctx.resolveLink(args, "goal").applyTo(task.goalId),
        courseId = ctx.resolveLink(args, "course").applyTo(task.courseId)
    )
    val apply: suspend () -> ToolResult = {
        ctx.io {
            ctx.repository.saveTask(
                candidate = updated,
                recurrenceFrequency = recurrence.frequency,
                recurrenceInterval = recurrence.interval,
                weekdaysMask = recurrence.weekdaysMask,
                recurrenceEndEpochDay = recurrence.endEpochDay,
                recurrenceOccurrenceLimit = recurrence.occurrenceLimit,
                reminderOffsets = reminders,
                editScope = editScope(scope)
            )
        }
        ctx.reschedule()
        val saved = ctx.io { ctx.repository.getTask(task.id) } ?: updated
        ToolResult.success(mapOf("task" to ctx.taskJson(saved), "scope" to JsonPrimitive(scope)))
    }
    if (task.seriesId != null && scope != "THIS") {
        val count = ctx.io { ctx.database.taskDao().getSeries(task.seriesId) }
            .count { scope == "ALL" || it.occurrenceIndex >= task.occurrenceIndex }
        val which = if (scope == "ALL") "all" else "this and future"
        return ctx.requireConfirmation("Update $which occurrences ($count) of \"${task.title}\".", apply)
    }
    return apply()
}

private suspend fun listTasks(ctx: ToolContext, args: ToolArgs): ToolResult {
    val status = args.enum("status", LIST_STATUSES) ?: "OPEN"
    val from = args.date("fromDate")?.toEpochDay()
    val to = args.date("toDate")?.toEpochDay()
    val projectId = (ctx.resolveLink(args, "project") as? ToolContext.Link.To)?.id
    val goalId = (ctx.resolveLink(args, "goal") as? ToolContext.Link.To)?.id
    val courseId = (ctx.resolveLink(args, "course") as? ToolContext.Link.To)?.id
    val queryTokens = args.text("query")?.titleTokens().orEmpty()
    val limit = args.int("limit", 1..ToolContext.MAX_LIST_LIMIT) ?: ToolContext.DEFAULT_LIST_LIMIT
    val today = ctx.today().toEpochDay()

    val matches = ctx.io { ctx.database.taskDao().getAll() }
        .asSequence()
        .filter { !it.archived }
        .filter { task ->
            when (status) {
                "OPEN" -> task.isOpen()
                "TODAY" -> task.isOpen() && task.dueEpochDay == today
                "OVERDUE" -> task.isOpen() && (task.dueEpochDay ?: Long.MAX_VALUE) < today
                "UPCOMING" -> task.isOpen() && (task.dueEpochDay ?: Long.MIN_VALUE) > today
                "ANYTIME" -> task.isOpen() && task.dueEpochDay == null
                "COMPLETED" -> task.status == ToolContext.STATUS_COMPLETED
                else -> true
            }
        }
        .filter { from == null || (it.dueEpochDay ?: Long.MIN_VALUE) >= from }
        .filter { to == null || (it.dueEpochDay ?: Long.MAX_VALUE) <= to }
        .filter { projectId == null || it.projectId == projectId }
        .filter { goalId == null || it.goalId == goalId }
        .filter { courseId == null || it.courseId == courseId }
        .filter { task ->
            queryTokens.isEmpty() ||
                "${task.title} ${task.description} ${task.category}".titleTokens().containsAll(queryTokens)
        }
        .sortedWith(
            if (status == "COMPLETED") compareByDescending { it.completedAtMillis ?: 0L }
            else compareBy<TaskEntity>({ it.dueEpochDay ?: Long.MAX_VALUE }, { it.dueMinuteOfDay ?: Int.MAX_VALUE }, { it.title })
        )
        .toList()
    return ToolResult.success(
        mapOf(
            "status" to JsonPrimitive(status),
            "total" to JsonPrimitive(matches.size),
            "tasks" to ctx.jsonList(matches.take(limit)) { ctx.taskJson(it) }
        )
    )
}

private suspend fun getTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args)
    val details = ctx.io {
        val database = ctx.database
        TaskDetails(
            subtasks = ctx.repository.getSubtasks(task.id),
            reminders = ctx.repository.reminderOffsets(DaymarkRepository.OWNER_TASK, task.id).sortedDescending(),
            rule = task.recurrenceRuleId?.let { database.recurrenceRuleDao().get(it) },
            project = task.projectId?.let { database.projectDao().get(it)?.title },
            goal = task.goalId?.let { database.goalDao().get(it)?.title },
            course = task.courseId?.let { database.courseDao().get(it)?.title }
        )
    }
    val extra = buildJsonObject {
        if (task.description.isNotBlank()) put("description", task.description)
        if (task.notes.isNotBlank()) put("notes", task.notes)
        task.estimatedDurationMinutes?.let { put("estimateMinutes", it) }
        details.project?.let { put("project", it) }
        details.goal?.let { put("goal", it) }
        details.course?.let { put("course", it) }
        put("reminderMinutesBefore", JsonArray(details.reminders.map(::JsonPrimitive)))
        put("subtasks", buildJsonArray {
            details.subtasks.forEach { subtask ->
                add(buildJsonObject {
                    put("id", subtask.id)
                    put("title", subtask.title)
                    put("done", subtask.isCompleted)
                })
            }
        })
        details.rule?.let { rule ->
            put("repeat", buildJsonObject {
                put("frequency", rule.frequency)
                put("every", rule.interval)
                if (rule.weekdaysMask != 0) {
                    put("days", JsonArray(RecurrenceEngine.selectedWeekdays(rule.weekdaysMask).map { JsonPrimitive(it.name.take(3)) }))
                }
                rule.endEpochDay?.let { put("until", LocalDate.ofEpochDay(it).toString()) }
                rule.occurrenceLimit?.let { put("count", it) }
            })
        }
    }
    return ToolResult.success(mapOf("task" to ctx.taskJson(task, extra)))
}

private data class TaskDetails(
    val subtasks: List<SubTaskEntity>,
    val reminders: List<Int>,
    val rule: com.daymark.app.data.RecurrenceRuleEntity?,
    val project: String?,
    val goal: String?,
    val course: String?
)

private suspend fun completeTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args, filter = TaskEntity::isOpen, label = "open task")
    ctx.io { ctx.repository.completeTask(task.id) }
    ctx.reschedule()
    return ToolResult.success(
        mapOf(
            "taskId" to JsonPrimitive(task.id),
            "title" to JsonPrimitive(task.title),
            "status" to JsonPrimitive(ToolContext.STATUS_COMPLETED)
        )
    )
}

private suspend fun uncompleteTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(
        args,
        filter = { !it.archived && it.status == ToolContext.STATUS_COMPLETED },
        label = "completed task"
    )
    ctx.io { ctx.repository.uncompleteTask(task.id) }
    ctx.reschedule()
    return ToolResult.success(mapOf("task" to ctx.taskJson(task.copy(status = DaymarkRepository.STATUS_PLANNED))))
}

private suspend fun addSubtasks(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args)
    val titles = args.stringList("subtasks").orEmpty().ifEmpty {
        listOfNotNull(args.text("title")).ifEmpty { invalidArgument("subtasks", "pass at least one checklist item.") }
    }
    val existing = ctx.io { ctx.repository.getSubtasks(task.id) }
    val added = titles.map { SubTaskEntity(taskId = task.id, title = it) }
    ctx.io { ctx.repository.saveSubtasks(task.id, existing + added) }
    return ToolResult.success(
        mapOf(
            "taskId" to JsonPrimitive(task.id),
            "title" to JsonPrimitive(task.title),
            "added" to JsonArray(titles.map(::JsonPrimitive)),
            "subtaskCount" to JsonPrimitive(existing.size + added.size)
        )
    )
}

private suspend fun completeSubtask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args)
    val subtaskRef = args.requireText("subtask")
    val done = args.bool("done") ?: true
    val subtasks = ctx.io { ctx.repository.getSubtasks(task.id) }
    val target = when (val resolution = resolveByIdOrTitle(subtasks, subtaskRef, null, SubTaskEntity::id, SubTaskEntity::title)) {
        is Resolution.Found -> resolution.item
        is Resolution.Ambiguous -> return ToolResult.failure(
            "AMBIGUOUS",
            "More than one checklist item matched; nothing was changed.",
            mapOf("candidates" to JsonArray(resolution.candidates.map { JsonPrimitive(it.title) }))
        )
        Resolution.NotFound -> return ToolResult.failure("NOT_FOUND", "No checklist item on \"${task.title}\" matched \"$subtaskRef\".")
    }
    val now = System.currentTimeMillis()
    ctx.io {
        ctx.repository.saveSubtasks(task.id, subtasks.map {
            if (it.id == target.id) it.copy(isCompleted = done, completedAtMillis = if (done) now else null) else it
        })
    }
    return ToolResult.success(
        mapOf(
            "task" to JsonPrimitive(task.title),
            "subtask" to JsonPrimitive(target.title),
            "done" to JsonPrimitive(done),
            "remaining" to JsonPrimitive(subtasks.count { !it.isCompleted && it.id != target.id } + if (done) 0 else 1)
        )
    )
}

private suspend fun deleteTask(ctx: ToolContext, args: ToolArgs): ToolResult {
    val task = ctx.resolveTask(args)
    val scope = args.enum("scope", SCOPES) ?: "THIS"
    val isSeries = task.seriesId != null
    val summary = when {
        !isSeries || scope == "THIS" -> "Delete task \"${task.title}\"${describeWhen(task)}."
        scope == "FUTURE" -> "Delete \"${task.title}\" from${describeWhen(task)} onward (all future occurrences)."
        else -> "Delete every occurrence of repeating task \"${task.title}\"."
    }
    return ctx.requireConfirmation(summary) {
        val snapshot = ctx.io {
            if (isSeries) {
                val deleteScope = when (scope) {
                    "FUTURE" -> RecurringDeleteScope.THIS_AND_FUTURE
                    "ALL" -> RecurringDeleteScope.ENTIRE_SERIES
                    else -> RecurringDeleteScope.THIS_OCCURRENCE
                }
                ctx.repository.deleteRecurringTask(task.id, deleteScope)
            } else {
                ctx.repository.deleteTask(task.id)
            }
        } ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That task no longer exists.")
        ctx.reschedule()
        ctx.actions.pushUndo("Restore task \"${task.title}\"") {
            ctx.io { ctx.repository.restoreTask(snapshot) }
            ctx.reschedule()
        }
        ToolResult.success(
            mapOf(
                "deleted" to JsonPrimitive(task.title),
                "occurrences" to JsonPrimitive(snapshot.taskIds.size),
                "undoAvailable" to JsonPrimitive(true)
            )
        )
    }
}

private suspend fun addReminder(ctx: ToolContext, args: ToolArgs): ToolResult {
    val title = args.requireText("title")
    val date = args.requireDate("date")
    val minute = args.minuteOfDay("time") ?: invalidArgument("time", "a time in HH:mm format is required.")
    val localDateTime = LocalDateTime.of(date, minuteToLocalTime(minute))
    val zone = ZoneId.systemDefault()
    if (zone.rules.getValidOffsets(localDateTime).isEmpty()) {
        invalidArgument("time", "that local time does not exist because of a daylight-saving change.")
    }
    if (!localDateTime.atZone(zone).toInstant().isAfter(Instant.now())) {
        return ToolResult.failure("PAST_TIME", "The reminder time must be in the future.")
    }

    return ctx.createMutex.withLock {
        val now = System.currentTimeMillis()
        val duplicate = ctx.io {
            val recent = ctx.database.taskDao().getAll().filter {
                !it.archived && it.title.normalizedTitle() == title.normalizedTitle() &&
                    it.dueEpochDay == date.toEpochDay() && it.dueMinuteOfDay == minute &&
                    now - it.createdAtMillis in 0..DEDUPE_WINDOW_MILLIS
            }
            val ids = recent.mapTo(hashSetOf()) { it.id }
            val withDueReminder = ctx.database.reminderDao().getEnabled()
                .filter { it.ownerType == DaymarkRepository.OWNER_TASK && it.ownerId in ids && it.offsetMinutes == 0 }
                .mapTo(hashSetOf()) { it.ownerId }
            recent.firstOrNull { it.id in withDueReminder }
        }
        if (duplicate != null) {
            return@withLock ToolResult.success(
                mapOf(
                    "deduplicated" to JsonPrimitive(true),
                    "message" to JsonPrimitive("An identical reminder was just created."),
                    "taskId" to JsonPrimitive(duplicate.id),
                    "date" to JsonPrimitive(date.toString()),
                    "time" to JsonPrimitive(formatMinute(minute))
                )
            )
        }
        val task = TaskEntity(title = title, dueEpochDay = date.toEpochDay(), dueMinuteOfDay = minute)
        ctx.io { ctx.repository.saveTask(task, reminderOffsets = setOf(0)) }
        val summary = ctx.reschedule()
        val alarmManager = ctx.context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        val inexact = !canScheduleExact || summary.inexactFallbacks > 0
        ToolResult.success(
            mapOf(
                "taskId" to JsonPrimitive(task.id),
                "title" to JsonPrimitive(task.title),
                "date" to JsonPrimitive(date.toString()),
                "time" to JsonPrimitive(formatMinute(minute)),
                "inexactFallback" to JsonPrimitive(inexact),
                "message" to JsonPrimitive(
                    if (inexact) "Reminder created; Android may deliver it later than the requested time."
                    else "Reminder created."
                )
            )
        )
    }
}
