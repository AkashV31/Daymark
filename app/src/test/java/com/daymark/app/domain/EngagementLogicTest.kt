package com.daymark.app.domain

import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import com.daymark.app.data.TaskCompletionEntity
import com.daymark.app.data.TaskEntity
import com.daymark.app.notifications.DailyBriefScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class EngagementLogicTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 9) // a Wednesday
    private val todayEpoch = today.toEpochDay()

    private fun millisOn(date: LocalDate, hour: Int = 10) = date.atTime(hour, 0).toInstant(zone).toEpochMilli()
    private fun completion(id: String, date: LocalDate) = TaskCompletionEntity(id, null, date.toEpochDay(), millisOn(date))

    @Test
    fun snapshotSplitsTodayOverdueAndDone() {
        val tasks = listOf(
            TaskEntity(id = "a", title = "Later today", dueEpochDay = todayEpoch, dueMinuteOfDay = 18 * 60),
            TaskEntity(id = "b", title = "Morning", dueEpochDay = todayEpoch, dueMinuteOfDay = 9 * 60),
            TaskEntity(id = "c", title = "Old", dueEpochDay = todayEpoch - 2),
            TaskEntity(id = "d", title = "Done", dueEpochDay = todayEpoch, status = "COMPLETED", completedAtMillis = millisOn(today)),
            TaskEntity(id = "e", title = "Archived", dueEpochDay = todayEpoch, archived = true)
        )
        val snapshot = TodaySnapshot.compute(tasks, emptyList(), emptyList(), today, zone)
        assertEquals(listOf("b", "a"), snapshot.openToday.map { it.id })
        assertEquals(listOf("c"), snapshot.overdue.map { it.id })
        assertEquals(3, snapshot.total)
        assertFalse(snapshot.dayComplete)
    }

    @Test
    fun dayCompleteOnlyWhenSomethingWasPlanned() {
        val empty = TodaySnapshot.compute(emptyList(), emptyList(), emptyList(), today, zone)
        assertFalse(empty.dayComplete)
        val done = TodaySnapshot.compute(
            listOf(TaskEntity(id = "d", title = "Done", dueEpochDay = todayEpoch, status = "COMPLETED", completedAtMillis = millisOn(today))),
            emptyList(), emptyList(), today, zone
        )
        assertTrue(done.dayComplete)
    }

    @Test
    fun snapshotIncludesMultiDayEventsAndNearDeadlines() {
        val events = listOf(
            EventEntity(id = "trip", title = "Trip", startEpochDay = todayEpoch - 1, endEpochDay = todayEpoch + 1),
            EventEntity(id = "next", title = "Next week", startEpochDay = todayEpoch + 7)
        )
        val deadlines = listOf(
            DeadlineEntity(id = "soon", title = "Essay", dueEpochDay = todayEpoch + 2),
            DeadlineEntity(id = "far", title = "Thesis", dueEpochDay = todayEpoch + 30)
        )
        val snapshot = TodaySnapshot.compute(emptyList(), events, deadlines, today, zone)
        assertEquals(listOf("trip"), snapshot.eventsToday.map { it.id })
        assertEquals(listOf("soon"), snapshot.deadlinesSoon.map { it.id })
    }

    @Test
    fun streakCountsBackFromYesterdayUntilTodayHasACompletion() {
        val completions = listOf(
            completion("1", today.minusDays(1)),
            completion("2", today.minusDays(2)),
            completion("3", today.minusDays(4))
        )
        assertEquals(2, ProgressInsights.streak(completions, today, zone))
        assertEquals(3, ProgressInsights.streak(completions + completion("4", today), today, zone))
        assertEquals(0, ProgressInsights.streak(listOf(completion("5", today.minusDays(3))), today, zone))
    }

    @Test
    fun weeklyRecapComparesLastFullWeekKindly() {
        val lastMonday = LocalDate.of(2026, 11, 30)
        val completions = (0 until 5).map { completion("l$it", lastMonday.plusDays(it.toLong())) } +
            (0 until 2).map { completion("p$it", lastMonday.minusWeeks(1).plusDays(it.toLong())) } +
            completion("now", today)
        val recap = ProgressInsights.lastWeek(completions, today, zone)
        assertEquals(lastMonday, recap.weekStart)
        assertEquals(5, recap.completed)
        assertEquals(2, recap.previousWeek)
        assertTrue(recap.bestRecent)
        assertTrue(recap.detail.contains("3 more"))
    }

    @Test
    fun morningBriefListsTasksAndFallsBackToCalmMessage() {
        val busy = TodaySnapshot.compute(
            listOf(TaskEntity(id = "a", title = "Call bank", dueEpochDay = todayEpoch)),
            listOf(EventEntity(id = "e", title = "Standup", startEpochDay = todayEpoch)),
            emptyList(), today, zone
        )
        val brief = DailyBriefComposer.morning(busy, "Akash")
        assertEquals("Good morning, Akash · 1 task, 1 event", brief.title)
        assertTrue(brief.body.contains("Call bank"))
        val calm = DailyBriefComposer.morning(TodaySnapshot.compute(emptyList(), emptyList(), emptyList(), today, zone))
        assertEquals("Good morning", calm.title)
        assertTrue(calm.body.startsWith("Nothing planned"))
    }

    @Test
    fun eveningPlanMentionsTomorrow() {
        val empty = TodaySnapshot.compute(emptyList(), emptyList(), emptyList(), today, zone)
        val tomorrow = TodaySnapshot.compute(
            listOf(TaskEntity(id = "t", title = "Gym", dueEpochDay = todayEpoch + 1)),
            emptyList(), emptyList(), today.plusDays(1), zone
        )
        val brief = DailyBriefComposer.evening(empty, tomorrow)
        assertEquals("Plan tomorrow?", brief.title)
        assertTrue(brief.body.contains("1 item"))
    }

    @Test
    fun briefTriggerIsLaterTodayOrTomorrow() {
        val now = LocalDateTime.of(2026, 12, 9, 9, 30)
        val later = DailyBriefScheduler.nextTrigger(now, 21 * 60, zone)
        assertEquals(LocalDateTime.of(2026, 12, 9, 21, 0).toInstant(zone).toEpochMilli(), later)
        val passed = DailyBriefScheduler.nextTrigger(now, 8 * 60, zone)
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0).toInstant(zone).toEpochMilli(), passed)
    }
}
