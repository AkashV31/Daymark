package com.daymark.app.domain

import com.daymark.app.data.TaskCompletionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class WeeklyCompletionSummary(
    val completions: List<TaskCompletionEntity>,
    val dailyCounts: List<Pair<LocalDate, Int>>
)

object CompletionInsights {
    fun lastSevenDays(
        completions: List<TaskCompletionEntity>,
        today: LocalDate,
        zone: ZoneId
    ): WeeklyCompletionSummary {
        val start = today.minusDays(6)
        val datedCompletions = completions.map { completion ->
            completion to Instant.ofEpochMilli(completion.completedAtMillis)
                .atZone(zone)
                .toLocalDate()
        }
        val inRange = datedCompletions.filter { (_, date) -> date in start..today }
        val countsByDate = inRange.groupingBy { (_, date) -> date }.eachCount()
        val dailyCounts = (0L..6L).map { offset ->
            val date = start.plusDays(offset)
            date to (countsByDate[date] ?: 0)
        }
        return WeeklyCompletionSummary(inRange.map { it.first }, dailyCounts)
    }
}
