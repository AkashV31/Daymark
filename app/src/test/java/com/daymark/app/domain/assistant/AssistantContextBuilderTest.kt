package com.daymark.app.domain.assistant

import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AssistantContextBuilderTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test
    fun allDayEventBlocksEverySuggestedWorkSlot() {
        val context = AssistantContextBuilder.build(
            tasks = emptyList(),
            events = listOf(
                EventEntity(
                    title = "Holiday",
                    startEpochDay = today.toEpochDay(),
                    isAllDay = true
                )
            ),
            deadlines = emptyList(),
            goals = emptyList(),
            goalActivities = emptyList(),
            courses = emptyList(),
            today = today
        )

        assertEquals(emptyList<TimeSlot>(), context.freeTimeSlots)
    }

    @Test
    fun upcomingDeadlinesExcludeOverdueItems() {
        val overdue = DeadlineEntity("overdue", title = "Overdue", dueEpochDay = today.minusDays(1).toEpochDay())
        val future = DeadlineEntity("future", title = "Future", dueEpochDay = today.plusDays(2).toEpochDay())

        val context = AssistantContextBuilder.build(
            tasks = emptyList(),
            events = emptyList(),
            deadlines = listOf(overdue, future),
            goals = emptyList(),
            goalActivities = emptyList(),
            courses = emptyList(),
            today = today
        )

        assertEquals(listOf(future), context.upcomingDeadlines)
    }
}
