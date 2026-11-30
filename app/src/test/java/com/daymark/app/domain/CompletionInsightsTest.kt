package com.daymark.app.domain

import com.daymark.app.data.TaskCompletionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CompletionInsightsTest {
    @Test
    fun overdueOccurrenceIsCountedOnItsActualCompletionDay() {
        val zone = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 11, 30)
        val completion = TaskCompletionEntity(
            taskId = "overdue-task",
            occurrenceDateEpochDay = today.minusDays(3).toEpochDay(),
            completedAtMillis = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        )

        val summary = CompletionInsights.lastSevenDays(listOf(completion), today, zone)

        assertEquals(listOf(completion), summary.completions)
        assertEquals(today to 1, summary.dailyCounts.last())
        assertEquals(0, summary.dailyCounts.first().second)
    }
}
