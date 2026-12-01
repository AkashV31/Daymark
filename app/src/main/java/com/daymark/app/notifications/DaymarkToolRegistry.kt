package com.daymark.app.notifications

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import com.daymark.app.DaymarkApplication
import com.daymark.app.data.GoalEntity
import com.daymark.app.data.NoteEntity
import com.daymark.app.data.TaskEntity
import com.daymark.app.data.DaymarkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.text.Normalizer
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.Locale

data class ToolParameter(
    val name: String,
    val type: String,
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String> = emptyList()
)

class DaymarkToolDefinition(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>,
    val execute: suspend (JsonObject) -> ToolResult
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

class DaymarkToolRegistry(private val app: DaymarkApplication) {
    private val reminderMutex = Mutex()
    private val toolDefinitions: List<DaymarkToolDefinition> by lazy { createDefinitions() }

    fun definitions(): List<DaymarkToolDefinition> = toolDefinitions

    fun definition(name: String): DaymarkToolDefinition? =
        toolDefinitions.firstOrNull { it.name == name }

    suspend fun execute(name: String, arguments: JsonObject): ToolResult =
        definition(name)?.execute?.invoke(arguments)
            ?: ToolResult.failure("UNKNOWN_TOOL", "No tool named '$name' is available.")

    private fun createDefinitions() = listOf(
        DaymarkToolDefinition(
            name = "add_task",
            description = "Create a task, optionally scheduled on a local date and time.",
            parameters = listOf(
                ToolParameter("title", "string", "Task title.", required = true),
                ToolParameter("description", "string", "Additional task details."),
                ToolParameter("priority", "string", "Priority: LOW, NORMAL, HIGH, or CRITICAL.", enumValues = PRIORITIES),
                ToolParameter("dueDate", "string", "Local date in YYYY-MM-DD format."),
                ToolParameter("dueTime", "string", "Local time in HH:mm format."),
                ToolParameter("reminderOffsetMinutes", "integer", "Minutes before the due time to remind.")
            )
        ) { args -> addTask(args) },
        DaymarkToolDefinition(
            name = "complete_task",
            description = "Complete one open task by ID or an unambiguous title query.",
            parameters = listOf(
                ToolParameter("taskId", "string", "ID of the open task."),
                ToolParameter("titleQuery", "string", "Words from the open task title.")
            )
        ) { args -> completeTask(args) },
        DaymarkToolDefinition(
            name = "list_tasks",
            description = "List up to 20 open tasks.",
            parameters = emptyList()
        ) { listTasks() },
        DaymarkToolDefinition(
            name = "add_reminder",
            description = "Create a task with a reminder at a local date and time.",
            parameters = listOf(
                ToolParameter("title", "string", "Reminder title.", required = true),
                ToolParameter("date", "string", "Local date in YYYY-MM-DD format.", required = true),
                ToolParameter("time", "string", "Local time in HH:mm format.", required = true)
            )
        ) { args -> addReminder(args) },
        DaymarkToolDefinition(
            name = "get_agenda",
            description = "List tasks, events, and deadlines in a local date range.",
            parameters = listOf(
                ToolParameter("startDate", "string", "Inclusive local start date in YYYY-MM-DD format.", required = true),
                ToolParameter("endDate", "string", "Inclusive local end date in YYYY-MM-DD format.", required = true)
            )
        ) { args -> getAgenda(args) },
        DaymarkToolDefinition(
            name = "search_notes",
            description = "Search active notes by title or content.",
            parameters = listOf(
                ToolParameter("query", "string", "Text to search for.", required = true)
            )
        ) { args -> searchNotes(args) },
        DaymarkToolDefinition(
            name = "create_note",
            description = "Create a note with a title, content, or both.",
            parameters = listOf(
                ToolParameter("title", "string", "Note title."),
                ToolParameter("content", "string", "Note body.")
            )
        ) { args -> createNote(args) },
        DaymarkToolDefinition(
            name = "list_deadlines",
            description = "List up to 20 active, incomplete deadlines.",
            parameters = emptyList()
        ) { listDeadlines() },
        DaymarkToolDefinition(
            name = "update_goal_progress",
            description = "Set the progress percentage for a goal by ID or an unambiguous title query.",
            parameters = listOf(
                ToolParameter("goalId", "string", "ID of the goal."),
                ToolParameter("titleQuery", "string", "Words from the goal title."),
                ToolParameter("progress", "integer", "Progress from 0 to 100.", required = true)
            )
        ) { args -> updateGoalProgress(args) }
    )

    private suspend fun addTask(arguments: JsonObject): ToolResult {
        val title = arguments.stringValue("title")?.trim()
            ?: return invalid("title", "A non-empty title is required.")
        if (title.isBlank()) return invalid("title", "A non-empty title is required.")
        val description = arguments.optionalString("description")
            ?: return invalid("description", "description must be a string.")
        val priority = if (arguments.containsKey("priority")) {
            arguments.optionalString("priority")?.uppercase(Locale.ROOT)
        } else {
            "NORMAL"
        } ?: return invalid("priority", "priority must be a string.")
        if (priority !in PRIORITIES) return invalid("priority", "priority must be LOW, NORMAL, HIGH, or CRITICAL.")
        val schedule = parseSchedule(arguments, "dueDate", "dueTime", "dueEpochDay", "dueMinuteOfDay")
            ?: return invalid("date/time", "Provide a valid dueDate (YYYY-MM-DD) and dueTime (HH:mm).")
        val offset = arguments.optionalInt("reminderOffsetMinutes")
        if (arguments.hasInvalidOptionalInt("reminderOffsetMinutes") || (offset != null && offset < 0)) {
            return invalid("reminderOffsetMinutes", "reminderOffsetMinutes must be a non-negative integer.")
        }

        val task = TaskEntity(
            title = title,
            description = description,
            priority = priority,
            dueEpochDay = schedule.epochDay,
            dueMinuteOfDay = schedule.minuteOfDay
        )
        withContext(Dispatchers.IO) {
            app.repository.saveTask(task, reminderOffsets = offset?.let { setOf(it) }.orEmpty())
            ReminderScheduler(app).rescheduleAll()
        }
        return ToolResult.success(
            mapOf(
                "taskId" to JsonPrimitive(task.id),
                "title" to JsonPrimitive(task.title)
            )
        )
    }

    private suspend fun completeTask(arguments: JsonObject): ToolResult {
        val taskId = arguments.optionalString("taskId")?.trim()
        val titleQuery = arguments.optionalString("titleQuery")?.trim()
        if (arguments.hasInvalidOptionalString("taskId") || arguments.hasInvalidOptionalString("titleQuery")) {
            return invalid("taskId/titleQuery", "taskId and titleQuery must be strings.")
        }
        if ((taskId.isNullOrBlank()) == (titleQuery.isNullOrBlank())) {
            return invalid("taskId/titleQuery", "Provide exactly one of taskId or titleQuery.")
        }
        val queryTokens = titleQuery?.titleTokens().orEmpty()
        if (!titleQuery.isNullOrBlank() && queryTokens.isEmpty()) {
            return invalid("titleQuery", "titleQuery must contain at least one word.")
        }

        val resolution = withContext(Dispatchers.IO) {
            val dao = app.database.taskDao()
            if (!taskId.isNullOrBlank()) {
                dao.get(taskId)?.takeIf { !it.archived && it.status !in CLOSED_TASK_STATUSES }
                    ?.let(TaskResolution::Found)
            } else {
                if (queryTokens.isEmpty()) return@withContext null
                val matches = dao.getAll()
                    .asSequence()
                    .filter { !it.archived && it.status !in CLOSED_TASK_STATUSES }
                    .filter { it.title.titleTokens().containsAll(queryTokens) }
                    .toList()
                when (matches.size) {
                    0 -> null
                    1 -> TaskResolution.Found(matches.single())
                    else -> TaskResolution.Ambiguous(matches)
                }
            }
        }

        val resolved = when (resolution) {
            is TaskResolution.Found -> resolution.task
            is TaskResolution.Ambiguous -> {
                val matches = resolution.tasks
                if (matches.isEmpty()) return ToolResult.failure("NOT_FOUND", "No open task matched that title.")
                return ToolResult.failure(
                    "AMBIGUOUS",
                    "More than one open task matched; no task was completed.",
                    mapOf("candidates" to taskCandidates(matches))
                )
            }
            null -> return ToolResult.failure("NOT_FOUND", "No open task matched that ID or title.")
        }

        withContext(Dispatchers.IO) {
            app.repository.completeTask(resolved.id)
            ReminderScheduler(app).rescheduleAll()
        }
        return ToolResult.success(
            mapOf(
                "taskId" to JsonPrimitive(resolved.id),
                "title" to JsonPrimitive(resolved.title),
                "status" to JsonPrimitive("COMPLETED")
            )
        )
    }

    private suspend fun listTasks(): ToolResult {
        val tasks = withContext(Dispatchers.IO) {
            app.database.taskDao().getOpenForAgent(MAX_LIST_RESULTS)
        }
        return ToolResult.success(mapOf("tasks" to buildJsonArray {
            tasks.forEach { task ->
                add(buildJsonObject {
                    put("id", task.id)
                    put("title", task.title)
                    put("status", task.status)
                    put("priority", task.priority)
                    task.dueEpochDay?.let { put("date", LocalDate.ofEpochDay(it).toString()) }
                    task.dueMinuteOfDay?.let { put("time", formatMinute(it)) }
                })
            }
        }))
    }

    private suspend fun addReminder(arguments: JsonObject): ToolResult = reminderMutex.withLock {
        val title = arguments.stringValue("title")?.trim()
            ?: return@withLock invalid("title", "A non-empty title is required.")
        if (title.isBlank()) return@withLock invalid("title", "A non-empty title is required.")
        val schedule = parseSchedule(arguments, "date", "time", "dueEpochDay", "dueMinuteOfDay")
            ?: return@withLock invalid("date/time", "Provide a valid date (YYYY-MM-DD) and time (HH:mm).")
        val epochDay = schedule.epochDay
            ?: return@withLock invalid("date", "A reminder date is required.")
        val minute = schedule.minuteOfDay
            ?: return@withLock invalid("time", "A reminder time is required.")
        val date = LocalDate.ofEpochDay(epochDay)
        val localDateTime = LocalDateTime.of(date, LocalTime.of(minute / 60, minute % 60))
        val zone = ZoneId.systemDefault()
        if (zone.rules.getValidOffsets(localDateTime).isEmpty()) {
            return@withLock invalid("time", "That local time does not exist because of a daylight-saving transition.")
        }
        val dueInstant = localDateTime.atZone(zone).toInstant()
        val now = Instant.now()
        if (!dueInstant.isAfter(now)) {
            return@withLock ToolResult.failure("PAST_TIME", "The reminder time must be in the future.")
        }

        val fingerprint = reminderFingerprint(title, epochDay, minute)
        val dedupeKey = "recent_${fingerprint}"
        val prefs = app.getSharedPreferences(REMINDER_DEDUPE_PREFS, Context.MODE_PRIVATE)
        val createdAt = System.currentTimeMillis()
        val recentTimestamp = prefs.getLong(dedupeKey, 0L)
        val dbDuplicate = withContext(Dispatchers.IO) {
            findRecentMatchingReminder(title, epochDay, minute, createdAt)
        }
        if (createdAt - recentTimestamp in 0..REMINDER_DEDUPE_WINDOW_MILLIS || dbDuplicate != null) {
            val existingId = dbDuplicate?.id
            return@withLock ToolResult.success(
                mapOf(
                    "deduplicated" to JsonPrimitive(true),
                    "message" to JsonPrimitive("An identical reminder was just created."),
                    "taskId" to JsonPrimitive(existingId.orEmpty()),
                    "date" to JsonPrimitive(date.toString()),
                    "time" to JsonPrimitive(formatMinute(minute))
                )
            )
        }

        val task = TaskEntity(
            title = title,
            dueEpochDay = epochDay,
            dueMinuteOfDay = minute
        )
        val scheduleSummary = withContext(Dispatchers.IO) {
            app.repository.saveTask(task, reminderOffsets = setOf(0))
            ReminderScheduler(app).rescheduleAll()
        }
        prefs.edit().putLong(dedupeKey, createdAt).apply()
        pruneDedupePreferences(prefs, createdAt)

        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        val inexactFallback = !canScheduleExact || scheduleSummary.inexactFallbacks > 0
        ToolResult.success(
            mapOf(
                "taskId" to JsonPrimitive(task.id),
                "title" to JsonPrimitive(task.title),
                "date" to JsonPrimitive(date.toString()),
                "time" to JsonPrimitive(formatMinute(minute)),
                "inexactFallback" to JsonPrimitive(inexactFallback),
                "message" to JsonPrimitive(
                    if (inexactFallback) "Reminder created; Android may deliver it later than the requested time."
                    else "Reminder created."
                )
            )
        )
    }

    private suspend fun findRecentMatchingReminder(
        title: String,
        epochDay: Long,
        minute: Int,
        nowMillis: Long
    ): TaskEntity? {
        val recentTasks = app.database.taskDao().getAll()
            .filter {
                !it.archived &&
                    it.title.normalizedTitle() == title.normalizedTitle() &&
                    it.dueEpochDay == epochDay &&
                    it.dueMinuteOfDay == minute &&
                    nowMillis - it.createdAtMillis in 0..REMINDER_DEDUPE_WINDOW_MILLIS
            }
        if (recentTasks.isEmpty()) return null
        val recentIds = recentTasks.mapTo(hashSetOf()) { it.id }
        val hasDueReminder = app.database.reminderDao().getEnabled().any {
            it.ownerType == DaymarkRepository.OWNER_TASK &&
                it.ownerId in recentIds &&
                it.offsetMinutes == 0
        }
        return recentTasks.firstOrNull().takeIf { hasDueReminder }
    }

    private suspend fun getAgenda(arguments: JsonObject): ToolResult {
        val start = parseRequiredDate(arguments, "startDate", "startEpochDay")
            ?: return invalid("startDate", "Provide a valid startDate in YYYY-MM-DD format.")
        val end = parseRequiredDate(arguments, "endDate", "endEpochDay")
            ?: return invalid("endDate", "Provide a valid endDate in YYYY-MM-DD format.")
        if (end.isBefore(start)) return invalid("date range", "endDate must be on or after startDate.")
        val items = withContext(Dispatchers.IO) {
            val database = app.database
            val tasks = database.taskDao().getAll()
                .filter { !it.archived && it.status !in CLOSED_TASK_STATUSES }
                .filter { it.dueEpochDay?.let { day -> day in start.toEpochDay()..end.toEpochDay() } == true }
                .map { task ->
                    AgendaItem(
                        kind = "task",
                        id = task.id,
                        title = task.title,
                        epochDay = requireNotNull(task.dueEpochDay),
                        minuteOfDay = task.dueMinuteOfDay,
                        status = task.status
                    )
                }
            val events = database.eventDao().getActive()
                .filter { it.startEpochDay in start.toEpochDay()..end.toEpochDay() }
                .map { event ->
                    AgendaItem("event", event.id, event.title, event.startEpochDay, event.startMinuteOfDay, null)
                }
            val deadlines = database.deadlineDao().getActive()
                .filter { !it.archived && it.status != "COMPLETED" }
                .filter { it.dueEpochDay in start.toEpochDay()..end.toEpochDay() }
                .map { deadline ->
                    AgendaItem("deadline", deadline.id, deadline.title, deadline.dueEpochDay, deadline.dueMinuteOfDay, deadline.status)
                }
            (tasks + events + deadlines)
                .sortedWith(compareBy<AgendaItem> { it.epochDay }.thenBy { it.minuteOfDay ?: -1 }.thenBy { it.title })
                .take(MAX_LIST_RESULTS)
        }
        return ToolResult.success(
            mapOf(
                "startDate" to JsonPrimitive(start.toString()),
                "endDate" to JsonPrimitive(end.toString()),
                "items" to buildJsonArray {
                    items.forEach { item ->
                        add(buildJsonObject {
                            put("type", item.kind)
                            put("id", item.id)
                            put("title", item.title)
                            put("date", LocalDate.ofEpochDay(item.epochDay).toString())
                            item.minuteOfDay?.let { put("time", formatMinute(it)) }
                            item.status?.let { put("status", it) }
                        })
                    }
                }
            )
        )
    }

    private suspend fun searchNotes(arguments: JsonObject): ToolResult {
        val query = arguments.stringValue("query")?.trim()
            ?: return invalid("query", "A non-empty search query is required.")
        if (query.isBlank()) return invalid("query", "A non-empty search query is required.")
        val notes = withContext(Dispatchers.IO) {
            app.database.noteDao().search(query).take(MAX_LIST_RESULTS)
        }
        return ToolResult.success(mapOf("notes" to buildJsonArray {
            notes.forEach { note ->
                add(buildJsonObject {
                    put("id", note.id)
                    put("title", note.title)
                    put("content", note.content.take(MAX_NOTE_CONTENT_LENGTH))
                })
            }
        }))
    }

    private suspend fun createNote(arguments: JsonObject): ToolResult {
        val title = arguments.optionalString("title")
            ?: return invalid("title", "title must be a string.")
        val content = arguments.optionalString("content")
            ?: return invalid("content", "content must be a string.")
        if (title.isBlank() && content.isBlank()) {
            return invalid("title/content", "Provide a title or note content.")
        }
        val note = NoteEntity(title = title.trim(), content = content)
        withContext(Dispatchers.IO) { app.repository.saveNote(note) }
        return ToolResult.success(
            mapOf("noteId" to JsonPrimitive(note.id), "title" to JsonPrimitive(note.title))
        )
    }

    private suspend fun listDeadlines(): ToolResult {
        val deadlines = withContext(Dispatchers.IO) {
            app.database.deadlineDao().getActive()
                .filter { !it.archived && it.status != "COMPLETED" }
                .take(MAX_LIST_RESULTS)
        }
        return ToolResult.success(mapOf("deadlines" to buildJsonArray {
            deadlines.forEach { deadline ->
                add(buildJsonObject {
                    put("id", deadline.id)
                    put("title", deadline.title)
                    put("date", LocalDate.ofEpochDay(deadline.dueEpochDay).toString())
                    deadline.dueMinuteOfDay?.let { put("time", formatMinute(it)) }
                    put("status", deadline.status)
                })
            }
        }))
    }

    private suspend fun updateGoalProgress(arguments: JsonObject): ToolResult {
        val goalId = arguments.optionalString("goalId")?.trim()
        val titleQuery = arguments.optionalString("titleQuery")?.trim()
        if (arguments.hasInvalidOptionalString("goalId") || arguments.hasInvalidOptionalString("titleQuery")) {
            return invalid("goalId/titleQuery", "goalId and titleQuery must be strings.")
        }
        if ((goalId.isNullOrBlank()) == (titleQuery.isNullOrBlank())) {
            return invalid("goalId/titleQuery", "Provide exactly one of goalId or titleQuery.")
        }
        if (!titleQuery.isNullOrBlank() && titleQuery.titleTokens().isEmpty()) {
            return invalid("titleQuery", "titleQuery must contain at least one word.")
        }
        val progress = arguments.intValue("progress")
            ?: return invalid("progress", "progress must be an integer from 0 to 100.")
        if (progress !in 0..100) return invalid("progress", "progress must be between 0 and 100.")

        val resolution = withContext(Dispatchers.IO) {
            val dao = app.database.goalDao()
            if (!goalId.isNullOrBlank()) {
                dao.get(goalId)?.takeIf { it.status != "ARCHIVED" }?.let { GoalResolution.Found(it) }
            } else {
                val tokens = titleQuery.orEmpty().titleTokens()
                val matches = dao.getAll()
                    .filter { it.status != "ARCHIVED" && it.title.titleTokens().containsAll(tokens) }
                when (matches.size) {
                    0 -> null
                    1 -> GoalResolution.Found(matches.single())
                    else -> GoalResolution.Ambiguous(matches)
                }
            }
        } ?: return ToolResult.failure("NOT_FOUND", "No active goal matched that ID or title.")
        val goal = when (resolution) {
            is GoalResolution.Found -> resolution.goal
            is GoalResolution.Ambiguous -> return ToolResult.failure(
                "AMBIGUOUS",
                "More than one active goal matched; no goal was updated.",
                mapOf("candidates" to goalCandidates(resolution.goals))
            )
        }
        withContext(Dispatchers.IO) {
            app.repository.saveGoal(goal.copy(progress = progress))
        }
        return ToolResult.success(
            mapOf(
                "goalId" to JsonPrimitive(goal.id),
                "title" to JsonPrimitive(goal.title),
                "progress" to JsonPrimitive(progress)
            )
        )
    }

    private fun parseSchedule(
        arguments: JsonObject,
        dateKey: String,
        timeKey: String,
        epochDayKey: String,
        minuteKey: String
    ): ParsedSchedule? {
        val day = parseDate(arguments, dateKey, epochDayKey) ?: if (
            arguments.containsKey(dateKey) || arguments.containsKey(epochDayKey)
        ) return null else null
        val minute = parseMinute(arguments, timeKey, minuteKey) ?: if (
            arguments.containsKey(timeKey) || arguments.containsKey(minuteKey)
        ) return null else null
        if ((arguments.containsKey(timeKey) || arguments.containsKey(minuteKey)) && day == null) return null
        return ParsedSchedule(day?.toEpochDay(), minute)
    }

    private fun parseDate(arguments: JsonObject, dateKey: String, epochDayKey: String): LocalDate? {
        if (arguments.containsKey(dateKey)) {
            val value = arguments.stringValue(dateKey) ?: return null
            return try {
                LocalDate.parse(value).takeIf { it.toString() == value }
            } catch (_: DateTimeParseException) {
                null
            }
        }
        if (!arguments.containsKey(epochDayKey)) return null
        val epochDay = arguments.longValue(epochDayKey) ?: return null
        return try {
            LocalDate.ofEpochDay(epochDay)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun parseMinute(arguments: JsonObject, timeKey: String, minuteKey: String): Int? {
        if (arguments.containsKey(timeKey)) {
            val value = arguments.stringValue(timeKey) ?: return null
            if (!value.matches(TIME_PATTERN)) return null
            return try {
                LocalTime.parse(value).let { it.hour * 60 + it.minute }
            } catch (_: DateTimeParseException) {
                null
            }
        }
        if (!arguments.containsKey(minuteKey)) return null
        return arguments.intValue(minuteKey)?.takeIf { it in 0 until MINUTES_PER_DAY }
    }

    private fun parseRequiredDate(arguments: JsonObject, dateKey: String, epochDayKey: String): LocalDate? {
        if (!arguments.containsKey(dateKey) && !arguments.containsKey(epochDayKey)) return null
        return parseDate(arguments, dateKey, epochDayKey)
    }

    private fun invalid(field: String, message: String) =
        ToolResult.failure("INVALID_ARGUMENT", "$field: $message")

    private fun taskCandidates(tasks: List<TaskEntity>): JsonArray = buildJsonArray {
        tasks.take(MAX_AMBIGUOUS_CANDIDATES).forEach { task ->
            add(buildJsonObject {
                put("id", task.id)
                put("title", task.title)
            })
        }
    }

    private fun goalCandidates(goals: List<GoalEntity>): JsonArray = buildJsonArray {
        goals.take(MAX_AMBIGUOUS_CANDIDATES).forEach { goal ->
            add(buildJsonObject {
                put("id", goal.id)
                put("title", goal.title)
            })
        }
    }

    private fun reminderFingerprint(title: String, epochDay: Long, minute: Int): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("${title.normalizedTitle()}|$epochDay|$minute".toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun pruneDedupePreferences(
        preferences: android.content.SharedPreferences,
        nowMillis: Long
    ) {
        val editor = preferences.edit()
        preferences.all.forEach { (key, value) ->
            if (key.startsWith("recent_") && value is Long &&
                nowMillis - value > REMINDER_DEDUPE_WINDOW_MILLIS
            ) {
                editor.remove(key)
            }
        }
        editor.apply()
    }

    private fun formatMinute(minute: Int): String =
        "%02d:%02d".format(Locale.ROOT, minute / 60, minute % 60)

    private fun JsonObject.stringValue(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.optionalString(key: String): String? {
        if (!containsKey(key)) return ""
        return stringValue(key)
    }

    private fun JsonObject.hasInvalidOptionalString(key: String): Boolean =
        containsKey(key) && stringValue(key) == null

    private fun JsonObject.intValue(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.optionalInt(key: String): Int? {
        if (!containsKey(key)) return null
        return intValue(key)
    }

    private fun JsonObject.hasInvalidOptionalInt(key: String): Boolean =
        containsKey(key) && intValue(key) == null

    private fun JsonObject.longValue(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun String.titleTokens(): Set<String> =
        Normalizer.normalize(this, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .split(TOKEN_SEPARATOR)
            .filter(String::isNotBlank)
            .toSet()

    private fun String.normalizedTitle(): String =
        Normalizer.normalize(this, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .trim()
            .split(TOKEN_SEPARATOR)
            .filter(String::isNotBlank)
            .joinToString(" ")

    private data class ParsedSchedule(val epochDay: Long?, val minuteOfDay: Int?)
    private sealed interface TaskResolution {
        data class Found(val task: TaskEntity) : TaskResolution
        data class Ambiguous(val tasks: List<TaskEntity>) : TaskResolution
    }

    private data class AgendaItem(
        val kind: String,
        val id: String,
        val title: String,
        val epochDay: Long,
        val minuteOfDay: Int?,
        val status: String?
    )

    private sealed interface GoalResolution {
        data class Found(val goal: GoalEntity) : GoalResolution
        data class Ambiguous(val goals: List<GoalEntity>) : GoalResolution
    }

    companion object {
        private const val MAX_LIST_RESULTS = 20
        private const val MAX_AMBIGUOUS_CANDIDATES = 5
        private const val MAX_NOTE_CONTENT_LENGTH = 2_000
        private const val REMINDER_DEDUPE_WINDOW_MILLIS = 60_000L
        private const val REMINDER_DEDUPE_PREFS = "daymark_ai_reminder_dedupe"
        private const val MINUTES_PER_DAY = 1_440
        private val PRIORITIES = listOf("LOW", "NORMAL", "HIGH", "CRITICAL")
        private val CLOSED_TASK_STATUSES = setOf("COMPLETED", "SKIPPED")
        private val TOKEN_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")
        private val TIME_PATTERN = Regex("\\d{2}:\\d{2}")
    }
}
