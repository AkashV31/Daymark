package com.daymark.app.domain

import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import com.daymark.app.data.TaskCompletionEntity
import com.daymark.app.data.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What "today" looks like. One definition shared by the Home screen, the home-screen
 * widget and the daily brief, so they never disagree.
 */
data class TodaySnapshot(
    val openToday: List<TaskEntity>,
    val completedToday: List<TaskEntity>,
    val overdue: List<TaskEntity>,
    val eventsToday: List<EventEntity>,
    val deadlinesSoon: List<DeadlineEntity>
) {
    val total: Int get() = openToday.size + completedToday.count { done -> openToday.none { it.id == done.id } }
    val progress: Float get() = if (total == 0) 0f else completedToday.size.coerceAtMost(total).toFloat() / total
    /** Everything planned for today is checked off (and there was something to do). */
    val dayComplete: Boolean get() = total > 0 && openToday.isEmpty()

    companion object {
        const val DEADLINE_HORIZON_DAYS = 3L

        fun compute(
            tasks: List<TaskEntity>,
            events: List<EventEntity>,
            deadlines: List<DeadlineEntity>,
            today: LocalDate,
            zone: ZoneId
        ): TodaySnapshot {
            val todayEpoch = today.toEpochDay()
            val open = tasks.filter { !it.archived && it.status != "COMPLETED" && it.status != "SKIPPED" }
            val openToday = open.filter { it.dueEpochDay == todayEpoch }
                .sortedWith(compareBy<TaskEntity> { it.dueMinuteOfDay ?: Int.MAX_VALUE }.thenBy { priorityRank(it.priority) })
            val completedToday = tasks.filter { task ->
                task.status == "COMPLETED" && task.completedAtMillis?.let {
                    Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today
                } == true
            }
            val overdue = open.filter { it.dueEpochDay != null && it.dueEpochDay < todayEpoch }
            val eventsToday = events.filter { event ->
                !event.archived && todayEpoch in event.startEpochDay..(event.endEpochDay ?: event.startEpochDay)
            }.sortedBy { if (it.isAllDay) -1 else it.startMinuteOfDay ?: -1 }
            val deadlinesSoon = deadlines.filter { deadline ->
                !deadline.archived && deadline.status != "COMPLETED" &&
                    deadline.dueEpochDay in todayEpoch..(todayEpoch + DEADLINE_HORIZON_DAYS)
            }.sortedBy { it.dueEpochDay }
            return TodaySnapshot(openToday, completedToday, overdue, eventsToday, deadlinesSoon)
        }

        private fun priorityRank(priority: String) = when (priority) {
            "CRITICAL" -> 0
            "HIGH" -> 1
            "NORMAL" -> 2
            else -> 3
        }
    }
}

/** Kindly framed progress: a streak and a weekly recap. Never used to scold. */
object ProgressInsights {
    /**
     * Consecutive days with at least one completion, ending today, or yesterday if
     * nothing is done yet today (the streak isn't "broken" until the day is over).
     */
    fun streak(completions: List<TaskCompletionEntity>, today: LocalDate, zone: ZoneId): Int {
        val days = completions.mapTo(HashSet()) {
            Instant.ofEpochMilli(it.completedAtMillis).atZone(zone).toLocalDate()
        }
        var cursor = if (today in days) today else today.minusDays(1)
        var count = 0
        while (cursor in days) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    data class WeeklyRecap(
        val weekStart: LocalDate,
        val completed: Int,
        val previousWeek: Int,
        /** True when last week beat every one of the [lookbackWeeks] before it. */
        val bestRecent: Boolean
    ) {
        val headline: String
            get() = when {
                completed == 0 -> "A quiet week"
                bestRecent && completed >= 3 -> "Your best week in a while"
                completed > previousWeek -> "More done than the week before"
                else -> "Last week, wrapped"
            }
        val detail: String
            get() = when {
                completed == 0 -> "Nothing was checked off last week. A fresh week starts now."
                previousWeek == 0 -> "You finished $completed ${plural(completed)} last week."
                completed > previousWeek -> "You finished $completed ${plural(completed)}, ${completed - previousWeek} more than the week before."
                else -> "You finished $completed ${plural(completed)} last week. Steady progress counts."
            }

        private fun plural(n: Int) = if (n == 1) "task" else "tasks"
    }

    /** Recap of the most recent full Monday-to-Sunday week before [today]. */
    fun lastWeek(
        completions: List<TaskCompletionEntity>,
        today: LocalDate,
        zone: ZoneId,
        lookbackWeeks: Int = 4
    ): WeeklyRecap {
        val thisWeekStart = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val lastWeekStart = thisWeekStart.minusWeeks(1)
        val countsByWeek = completions.groupingBy { completion ->
            val date = Instant.ofEpochMilli(completion.completedAtMillis).atZone(zone).toLocalDate()
            ChronoUnit.WEEKS.between(lastWeekStart, date.minusDays((date.dayOfWeek.value - 1).toLong()))
        }.eachCount()
        val completed = countsByWeek[0L] ?: 0
        val previous = countsByWeek[-1L] ?: 0
        val earlier = (1..lookbackWeeks).map { countsByWeek[-it.toLong()] ?: 0 }
        return WeeklyRecap(lastWeekStart, completed, previous, earlier.all { completed > it })
    }
}
