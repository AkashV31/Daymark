package com.daymark.app.ai.tools

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId

private const val OVERVIEW_ITEMS = 10
private const val DEADLINE_HORIZON_DAYS = 7

internal fun overviewTools(ctx: ToolContext): List<DaymarkToolDefinition> = listOf(
    DaymarkToolDefinition(
        name = "get_overview",
        description = "Snapshot of today and the week ahead: tasks due today, overdue tasks, tasks due in the next 7 days, today's events, deadlines in the next 7 days, and active goals. Use first for 'what's on today', 'what's due this week' or to find items.",
        parameters = emptyList()
    ) { getOverview(ctx) },
    DaymarkToolDefinition(
        name = "search_all",
        description = "Search every kind of item (tasks, events, deadlines, notes, goals, projects, courses) by words. Use to find the ID of something before editing it.",
        parameters = listOf(ToolParameter("query", "string", "At least 2 characters.", required = true))
    ) { args -> searchAll(ctx, args) }
)

private suspend fun getOverview(ctx: ToolContext): ToolResult {
    val today = ctx.today()
    val todayDay = today.toEpochDay()
    return ctx.io {
        val database = ctx.database
        val open = database.taskDao().getAll().filter { it.isOpen() }
        val dueToday = open.filter { it.dueEpochDay == todayDay }.sortedBy { it.dueMinuteOfDay ?: Int.MAX_VALUE }
        val dueThisWeek = open.filter { (it.dueEpochDay ?: -1) in todayDay + 1..todayDay + DEADLINE_HORIZON_DAYS }
            .sortedWith(compareBy({ it.dueEpochDay }, { it.dueMinuteOfDay ?: Int.MAX_VALUE }))
        val overdue = open.filter { (it.dueEpochDay ?: Long.MAX_VALUE) < todayDay }.sortedBy { it.dueEpochDay }
        val events = database.eventDao().getActive().filter {
            it.startEpochDay <= todayDay && (it.endEpochDay ?: it.startEpochDay) >= todayDay
        }
        val deadlines = database.deadlineDao().getActive().filter {
            it.status != ToolContext.STATUS_COMPLETED && it.dueEpochDay in todayDay..todayDay + DEADLINE_HORIZON_DAYS
        }
        val goals = database.goalDao().getAll().filter { it.status == "ACTIVE" }
        val zone = ZoneId.systemDefault()
        val completedToday = database.taskDao().getAll().count { task ->
            task.status == ToolContext.STATUS_COMPLETED && task.completedAtMillis?.let { millis ->
                Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() == today
            } == true
        }
        ToolResult.success(
            mapOf(
                "today" to JsonPrimitive(today.toString()),
                "dayOfWeek" to JsonPrimitive(today.dayOfWeek.name),
                "completedToday" to JsonPrimitive(completedToday),
                "dueToday" to ctx.jsonList(dueToday.take(OVERVIEW_ITEMS)) { ctx.taskJson(it) },
                "overdue" to ctx.jsonList(overdue.take(OVERVIEW_ITEMS)) { ctx.taskJson(it) },
                "overdueTotal" to JsonPrimitive(overdue.size),
                "dueNext7Days" to ctx.jsonList(dueThisWeek.take(OVERVIEW_ITEMS)) { ctx.taskJson(it) },
                "eventsToday" to ctx.jsonList(events.take(OVERVIEW_ITEMS)) { ctx.eventJson(it) },
                "deadlinesNext7Days" to ctx.jsonList(deadlines.take(OVERVIEW_ITEMS)) { deadline ->
                    buildJsonObject {
                        ctx.deadlineJson(deadline).forEach { (key, value) -> put(key, value) }
                        put("daysLeft", deadline.dueEpochDay - todayDay)
                    }
                },
                "activeGoals" to ctx.jsonList(goals.take(OVERVIEW_ITEMS)) { ctx.goalJson(it) },
                "openTasksNoDate" to JsonPrimitive(open.count { it.dueEpochDay == null })
            )
        )
    }
}

private suspend fun searchAll(ctx: ToolContext, args: ToolArgs): ToolResult {
    val query = args.requireText("query")
    if (query.length < 2) invalidArgument("query", "use at least 2 characters.")
    val results = ctx.io { ctx.repository.search(query) }
    return ToolResult.success(
        mapOf(
            "total" to JsonPrimitive(results.size),
            "results" to ctx.jsonList(results.take(ToolContext.MAX_LIST_LIMIT)) { result ->
                buildJsonObject {
                    put("type", result.type.lowercase())
                    put("id", result.id)
                    put("title", result.title)
                    if (result.subtitle.isNotBlank()) put("detail", result.subtitle)
                }
            }
        )
    )
}
