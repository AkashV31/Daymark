package com.daymark.app.ai.tools

import com.daymark.app.data.DaymarkRepository
import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import com.daymark.app.domain.RecurrenceEngine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

private const val MAX_AGENDA_DAYS = 62
private const val MAX_AGENDA_ITEMS = 60
private const val MAX_PROJECTION_STEPS = 400
private const val MAX_REMINDER_OFFSET = 60 * 24 * 14

private val EVENT_REF = listOf(
    ToolParameter("eventId", "string", "Event ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the event title (when no ID).")
)
private val DEADLINE_REF = listOf(
    ToolParameter("deadlineId", "string", "Deadline ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the deadline title (when no ID).")
)
private val REMINDERS = ToolParameter(
    "reminderMinutesBefore", "array", "Reminders in minutes before the start/due time.", itemType = "integer"
)
private val EVENT_FIELDS = listOf(
    ToolParameter("date", "string", "Start date YYYY-MM-DD."),
    ToolParameter("startTime", "string", "Start time HH:mm."),
    ToolParameter("endTime", "string", "End time HH:mm."),
    ToolParameter("endDate", "string", "End date YYYY-MM-DD for multi-day events."),
    ToolParameter("allDay", "boolean", "All-day event (ignores times)."),
    ToolParameter("description", "string", "Details or location."),
    ToolParameter("category", "string", "Category label."),
    ToolParameter("project", "string", "Project name or ID (\"\" to unlink)."),
    ToolParameter("course", "string", "Course name or ID (\"\" to unlink)."),
    REMINDERS
)
private val DEADLINE_FIELDS = listOf(
    ToolParameter("date", "string", "Due date YYYY-MM-DD."),
    ToolParameter("time", "string", "Due time HH:mm."),
    ToolParameter("description", "string", "Details."),
    ToolParameter("category", "string", "Category label."),
    ToolParameter("project", "string", "Project name or ID (\"\" to unlink)."),
    ToolParameter("course", "string", "Course name or ID (\"\" to unlink)."),
    REMINDERS
)

internal fun scheduleTools(ctx: ToolContext): List<DaymarkToolDefinition> = listOf(
    DaymarkToolDefinition(
        name = "get_agenda",
        description = "Everything scheduled between two dates: tasks (including repeats), events, and deadlines.",
        parameters = listOf(
            ToolParameter("startDate", "string", "First day YYYY-MM-DD.", required = true),
            ToolParameter("endDate", "string", "Last day YYYY-MM-DD (max 62 days later).", required = true)
        )
    ) { args -> getAgenda(ctx, args) },
    DaymarkToolDefinition(
        name = "add_event",
        description = "Add a calendar event (a class, meeting, appointment) at a date and optional time.",
        parameters = listOf(ToolParameter("title", "string", "Event title.", required = true)) +
            EVENT_FIELDS.map { if (it.name == "date") it.copy(required = true) else it }
    ) { args -> addEvent(ctx, args) },
    DaymarkToolDefinition(
        name = "update_event",
        description = "Edit or move an event. Only the fields you pass change.",
        parameters = EVENT_REF + ToolParameter("title", "string", "New title.") + EVENT_FIELDS
    ) { args -> updateEvent(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_event",
        description = "Delete an event (needs the user's confirmation; can be undone).",
        parameters = EVENT_REF
    ) { args -> deleteEvent(ctx, args) },
    DaymarkToolDefinition(
        name = "add_deadline",
        description = "Add a deadline (something due by a date, like an assignment or bill).",
        parameters = listOf(ToolParameter("title", "string", "Deadline title.", required = true)) +
            DEADLINE_FIELDS.map { if (it.name == "date") it.copy(required = true) else it }
    ) { args -> addDeadline(ctx, args) },
    DaymarkToolDefinition(
        name = "update_deadline",
        description = "Edit or move a deadline. Only the fields you pass change.",
        parameters = DEADLINE_REF + ToolParameter("title", "string", "New title.") + DEADLINE_FIELDS
    ) { args -> updateDeadline(ctx, args) },
    DaymarkToolDefinition(
        name = "complete_deadline",
        description = "Mark a deadline as done.",
        parameters = DEADLINE_REF
    ) { args -> completeDeadline(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_deadline",
        description = "Delete a deadline (needs the user's confirmation; can be undone).",
        parameters = DEADLINE_REF
    ) { args -> deleteDeadline(ctx, args) },
    DaymarkToolDefinition(
        name = "list_deadlines",
        description = "List open deadlines, soonest first.",
        parameters = listOf(
            ToolParameter("withinDays", "integer", "Only those due within this many days from today."),
            ToolParameter("includeCompleted", "boolean", "Also list completed deadlines.")
        )
    ) { args -> listDeadlines(ctx, args) }
)

// ---- Agenda --------------------------------------------------------------------------------

private data class AgendaItem(
    val type: String,
    val id: String,
    val title: String,
    val day: Long,
    val minute: Int?,
    val status: String?,
    val projected: Boolean = false
)

private suspend fun getAgenda(ctx: ToolContext, args: ToolArgs): ToolResult {
    val start = args.requireDate("startDate")
    val end = args.requireDate("endDate")
    if (end.isBefore(start)) invalidArgument("endDate", "must be on or after startDate.")
    if (end.toEpochDay() - start.toEpochDay() > MAX_AGENDA_DAYS) invalidArgument("endDate", "keep the range to $MAX_AGENDA_DAYS days or less.")
    val range = start.toEpochDay()..end.toEpochDay()

    val items = ctx.io {
        val database = ctx.database
        val rules = database.recurrenceRuleDao().getAll().associateBy { it.id }
        val openTasks = database.taskDao().getAll().filter { it.isOpen() && it.dueEpochDay != null }
        val result = mutableListOf<AgendaItem>()
        openTasks.forEach { task ->
            val due = requireNotNull(task.dueEpochDay)
            if (due in range) result += AgendaItem("task", task.id, task.title, due, task.dueMinuteOfDay, task.status)
            // Project future occurrences of a series from its latest open occurrence only.
            val rule = task.recurrenceRuleId?.let(rules::get) ?: return@forEach
            val latestOpenInSeries = openTasks.filter { it.seriesId != null && it.seriesId == task.seriesId }
                .maxByOrNull { it.occurrenceIndex }
            if (latestOpenInSeries != null && latestOpenInSeries.id != task.id) return@forEach
            val seen = openTasks.filter { it.seriesId != null && it.seriesId == task.seriesId }
                .mapNotNullTo(hashSetOf()) { it.dueEpochDay }
            var cursor = LocalDate.ofEpochDay(due)
            var index = task.occurrenceIndex
            repeat(MAX_PROJECTION_STEPS) {
                val next = RecurrenceEngine.nextOccurrence(cursor, rule, currentOccurrenceIndex = index) ?: return@forEach
                val day = next.toEpochDay()
                if (day > range.last) return@forEach
                if (day in range && day !in seen) {
                    result += AgendaItem("task", task.id, task.title, day, task.dueMinuteOfDay, "PLANNED", projected = true)
                }
                cursor = next
                index++
            }
        }
        database.eventDao().getActive()
            .filter { event ->
                val last = event.endEpochDay ?: event.startEpochDay
                event.startEpochDay <= range.last && last >= range.first
            }
            .forEach { event ->
                result += AgendaItem(
                    "event", event.id, event.title, maxOf(event.startEpochDay, range.first),
                    if (event.isAllDay) null else event.startMinuteOfDay, null
                )
            }
        database.deadlineDao().getActive()
            .filter { it.status != ToolContext.STATUS_COMPLETED && it.dueEpochDay in range }
            .forEach { result += AgendaItem("deadline", it.id, it.title, it.dueEpochDay, it.dueMinuteOfDay, it.status) }
        result.sortedWith(compareBy<AgendaItem>({ it.day }, { it.minute ?: -1 }, { it.title }))
    }
    return ToolResult.success(
        mapOf(
            "startDate" to JsonPrimitive(start.toString()),
            "endDate" to JsonPrimitive(end.toString()),
            "total" to JsonPrimitive(items.size),
            "items" to ctx.jsonList(items.take(MAX_AGENDA_ITEMS)) { item ->
                buildJsonObject {
                    put("type", item.type)
                    put("id", item.id)
                    put("title", item.title)
                    put("date", LocalDate.ofEpochDay(item.day).toString())
                    item.minute?.let { put("time", formatMinute(it)) }
                    item.status?.let { put("status", it) }
                    if (item.projected) put("repeat", true)
                }
            }
        )
    )
}

// ---- Events --------------------------------------------------------------------------------

private suspend fun addEvent(ctx: ToolContext, args: ToolArgs): ToolResult {
    val title = args.requireText("title")
    val event = applyEventFields(ctx, args, EventEntity(title = title, startEpochDay = args.requireDate("date").toEpochDay()))
    val reminders = args.intList("reminderMinutesBefore", 0..MAX_REMINDER_OFFSET)?.toSet().orEmpty()
    ctx.io { ctx.repository.saveEvent(event, reminders) }
    if (reminders.isNotEmpty()) ctx.reschedule()
    return ToolResult.success(mapOf("event" to ctx.eventJson(event)))
}

private suspend fun updateEvent(ctx: ToolContext, args: ToolArgs): ToolResult {
    val existing = ctx.resolveEvent(args)
    val event = applyEventFields(ctx, args, existing.copy(title = args.text("title") ?: existing.title))
    val reminders = args.intList("reminderMinutesBefore", 0..MAX_REMINDER_OFFSET)?.toSet()
        ?: ctx.io { ctx.repository.reminderOffsets(DaymarkRepository.OWNER_EVENT, existing.id) }
    ctx.io { ctx.repository.saveEvent(event, reminders) }
    ctx.reschedule()
    return ToolResult.success(mapOf("event" to ctx.eventJson(event)))
}

private suspend fun applyEventFields(ctx: ToolContext, args: ToolArgs, base: EventEntity): EventEntity {
    val start = args.date("date")?.toEpochDay() ?: base.startEpochDay
    val allDay = args.bool("allDay") ?: base.isAllDay
    val startMinute = if (allDay) null else args.minuteOfDay("startTime") ?: base.startMinuteOfDay
    val endMinute = if (allDay) null else args.minuteOfDay("endTime") ?: base.endMinuteOfDay
    // Moving the start date shifts a multi-day end date with it unless a new end is given.
    val shiftedEnd = base.endEpochDay?.let { it + (start - base.startEpochDay) }
    val end = args.date("endDate")?.toEpochDay() ?: shiftedEnd
    if (end != null && end < start) invalidArgument("endDate", "must be on or after the start date.")
    if (endMinute != null && startMinute != null && (end ?: start) == start && endMinute < startMinute) {
        invalidArgument("endTime", "must be after the start time.")
    }
    if (endMinute != null && startMinute == null) invalidArgument("startTime", "pass a start time with the end time.")
    return base.copy(
        startEpochDay = start,
        startMinuteOfDay = startMinute,
        endEpochDay = end,
        endMinuteOfDay = endMinute,
        isAllDay = allDay,
        description = args.string("description") ?: base.description,
        category = args.string("category")?.trim() ?: base.category,
        projectId = ctx.resolveLink(args, "project").applyTo(base.projectId),
        courseId = ctx.resolveLink(args, "course").applyTo(base.courseId)
    )
}

private suspend fun deleteEvent(ctx: ToolContext, args: ToolArgs): ToolResult {
    val event = ctx.resolveEvent(args)
    val time = if (event.isAllDay) "" else event.startMinuteOfDay?.let { " ${formatMinute(it)}" }.orEmpty()
    return ctx.requireConfirmation("Delete event \"${event.title}\" (${LocalDate.ofEpochDay(event.startEpochDay)}$time).") {
        val snapshot = ctx.io { ctx.repository.deleteEvent(event.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That event no longer exists.")
        ctx.reschedule()
        ctx.actions.pushUndo("Restore event \"${event.title}\"") {
            ctx.io { ctx.repository.restoreEvent(snapshot) }
            ctx.reschedule()
        }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(event.title), "undoAvailable" to JsonPrimitive(true)))
    }
}

// ---- Deadlines -----------------------------------------------------------------------------

private suspend fun addDeadline(ctx: ToolContext, args: ToolArgs): ToolResult {
    val title = args.requireText("title")
    val deadline = applyDeadlineFields(ctx, args, DeadlineEntity(title = title, dueEpochDay = args.requireDate("date").toEpochDay()))
    val reminders = args.intList("reminderMinutesBefore", 0..MAX_REMINDER_OFFSET)?.toSet().orEmpty()
    ctx.io { ctx.repository.saveDeadline(deadline, reminders) }
    if (reminders.isNotEmpty()) ctx.reschedule()
    return ToolResult.success(mapOf("deadline" to ctx.deadlineJson(deadline)))
}

private suspend fun updateDeadline(ctx: ToolContext, args: ToolArgs): ToolResult {
    val existing = ctx.resolveDeadline(args)
    val deadline = applyDeadlineFields(ctx, args, existing.copy(title = args.text("title") ?: existing.title))
    val reminders = args.intList("reminderMinutesBefore", 0..MAX_REMINDER_OFFSET)?.toSet()
        ?: ctx.io { ctx.repository.reminderOffsets(DaymarkRepository.OWNER_DEADLINE, existing.id) }
    ctx.io { ctx.repository.saveDeadline(deadline, reminders) }
    ctx.reschedule()
    return ToolResult.success(mapOf("deadline" to ctx.deadlineJson(deadline)))
}

private suspend fun applyDeadlineFields(ctx: ToolContext, args: ToolArgs, base: DeadlineEntity): DeadlineEntity =
    base.copy(
        dueEpochDay = args.date("date")?.toEpochDay() ?: base.dueEpochDay,
        dueMinuteOfDay = args.minuteOfDay("time") ?: base.dueMinuteOfDay,
        description = args.string("description") ?: base.description,
        category = args.string("category")?.trim() ?: base.category,
        projectId = ctx.resolveLink(args, "project").applyTo(base.projectId),
        courseId = ctx.resolveLink(args, "course").applyTo(base.courseId)
    )

private suspend fun completeDeadline(ctx: ToolContext, args: ToolArgs): ToolResult {
    val deadline = ctx.resolveDeadline(args, includeCompleted = false)
    ctx.io { ctx.repository.completeDeadline(deadline.id) }
    ctx.reschedule()
    return ToolResult.success(
        mapOf("deadline" to ctx.deadlineJson(deadline.copy(status = ToolContext.STATUS_COMPLETED)))
    )
}

private suspend fun deleteDeadline(ctx: ToolContext, args: ToolArgs): ToolResult {
    val deadline = ctx.resolveDeadline(args)
    return ctx.requireConfirmation("Delete deadline \"${deadline.title}\" (due ${LocalDate.ofEpochDay(deadline.dueEpochDay)}).") {
        val snapshot = ctx.io { ctx.repository.deleteDeadline(deadline.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That deadline no longer exists.")
        ctx.reschedule()
        ctx.actions.pushUndo("Restore deadline \"${deadline.title}\"") {
            ctx.io { ctx.repository.restoreDeadline(snapshot) }
            ctx.reschedule()
        }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(deadline.title), "undoAvailable" to JsonPrimitive(true)))
    }
}

private suspend fun listDeadlines(ctx: ToolContext, args: ToolArgs): ToolResult {
    val withinDays = args.int("withinDays", 0..3650)
    val includeCompleted = args.bool("includeCompleted") == true
    val today = ctx.today().toEpochDay()
    val deadlines = ctx.io { ctx.database.deadlineDao().getActive() }
        .filter { includeCompleted || it.status != ToolContext.STATUS_COMPLETED }
        .filter { withinDays == null || it.dueEpochDay <= today + withinDays }
        .take(ToolContext.MAX_LIST_LIMIT)
    return ToolResult.success(mapOf("deadlines" to ctx.jsonList(deadlines) { deadlineWithDaysLeft(ctx, it, today) }))
}

private fun deadlineWithDaysLeft(ctx: ToolContext, deadline: DeadlineEntity, today: Long): JsonObject {
    val base = ctx.deadlineJson(deadline)
    return JsonObject(base + ("daysLeft" to JsonPrimitive(deadline.dueEpochDay - today)))
}
