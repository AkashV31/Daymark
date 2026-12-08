package com.daymark.app.ai.tools

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daymark.app.data.DaymarkDatabase
import com.daymark.app.data.DaymarkRepository
import com.daymark.app.data.NoteEntity
import com.daymark.app.data.ProjectEntity
import com.daymark.app.notifications.ReminderScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Exercises the shared tool registry end-to-end against an in-memory database. */
@RunWith(AndroidJUnit4::class)
class ToolRegistryTest {
    private lateinit var database: DaymarkDatabase
    private lateinit var repository: DaymarkRepository
    private lateinit var registry: DaymarkToolRegistry
    private var reschedules = 0

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DaymarkDatabase::class.java).allowMainThreadQueries().build()
        repository = DaymarkRepository(database)
        registry = DaymarkToolRegistry(context, database, repository) {
            reschedules++
            ReminderScheduler.ScheduleSummary(scheduled = 0, exact = 0, inexactFallbacks = 0, skippedPast = 0)
        }
    }

    @After fun tearDown() = database.close()

    private fun call(name: String, json: String = "{}"): ToolResult = runBlocking {
        registry.execute(name, Json.parseToJsonElement(json) as JsonObject)
    }

    private fun ToolResult.string(vararg path: String): String {
        var element: JsonObject = json
        path.dropLast(1).forEach { element = element[it]!!.jsonObject }
        return element[path.last()]!!.jsonPrimitive.content
    }

    @Test fun overviewListsTasksDueThisWeek() {
        val inThreeDays = LocalDate.now().plusDays(3)
        val later = LocalDate.now().plusDays(20)
        assertTrue(call("add_task", """{"title":"Lab report","dueDate":"$inThreeDays"}""").ok)
        assertTrue(call("add_task", """{"title":"Far away","dueDate":"$later"}""").ok)
        val week = call("get_overview").json["dueNext7Days"].toString()
        assertTrue(week, week.contains("Lab report"))
        assertFalse(week, week.contains("Far away"))
    }

    @Test fun addTaskSkipsUnknownLinksWithWarningInsteadOfFailing() = runBlocking {
        // Small models often invent project/course names; the task itself should still be saved.
        val result = call(
            "add_task",
            """{"title":"Submit lab report","dueDate":"2027-01-01","project":"Course Project","course":"Course Name"}"""
        )
        assertTrue(result.compactJson(), result.ok)
        val task = database.taskDao().get(result.string("task", "id"))!!
        assertNull(task.projectId)
        assertNull(task.courseId)
        val warnings = result.json["warnings"].toString()
        assertTrue(warnings, warnings.contains("Course Project") && warnings.contains("Course Name"))

        // Editing an existing task stays strict.
        val update = call("update_task", """{"taskId":"${task.id}","project":"Nope"}""")
        assertFalse(update.ok)
        assertEquals("NOT_FOUND", update.errorCode)
    }

    @Test fun addTaskFilesUnderProjectWithRecurrenceSubtasksAndReminders() = runBlocking {
        repository.saveProject(ProjectEntity(title = "Physics"))
        val friday = LocalDate.of(2027, 1, 1)
        val result = call(
            "add_task",
            """{"title":"Submit lab report","dueDate":"$friday","dueTime":"17:00","project":"physics",
               "recurrence":"WEEKLY","subtasks":["Write up","Graphs"],"reminderMinutesBefore":[0,60]}"""
        )
        assertTrue(result.compactJson(), result.ok)
        val task = database.taskDao().get(result.string("task", "id"))!!
        assertEquals(database.projectDao().getAll().single().id, task.projectId)
        assertEquals(17 * 60, task.dueMinuteOfDay)
        val rule = database.recurrenceRuleDao().get(task.recurrenceRuleId!!)!!
        assertEquals("WEEKLY", rule.frequency)
        assertEquals(1 shl 4, rule.weekdaysMask) // Friday
        assertEquals(listOf("Write up", "Graphs"), repository.getSubtasks(task.id).map { it.title })
        assertEquals(setOf(0, 60), repository.reminderOffsets(DaymarkRepository.OWNER_TASK, task.id))

        val duplicate = call("add_task", """{"title":"Submit lab report","dueDate":"$friday","dueTime":"17:00"}""")
        assertEquals("true", duplicate.string("deduplicated"))
        assertEquals(1, database.taskDao().getAll().size)
    }

    @Test fun unknownProjectIsReportedNotInvented() {
        // The task is kept, but no "History" project is made up and the miss is reported.
        val result = call("add_task", """{"title":"Essay","project":"History"}""")
        assertTrue(result.compactJson(), result.ok)
        assertTrue(result.json["warnings"].toString().contains("History"))
        assertTrue(runBlocking { database.projectDao().getAll().isEmpty() })
        assertNull(runBlocking { database.taskDao().getAll().single().projectId })
    }

    @Test fun updateTaskReschedulesAndKeepsRepeatRule() = runBlocking {
        val created = call("add_task", """{"title":"Gym","dueDate":"2027-01-04","recurrence":"DAILY","reminderMinutesBefore":[15]}""")
        val id = created.string("task", "id")
        val moved = call("update_task", """{"taskId":"$id","dueDate":"2027-01-05","dueTime":"07:30"}""")
        assertTrue(moved.compactJson(), moved.ok)
        val task = database.taskDao().get(id)!!
        assertEquals(LocalDate.of(2027, 1, 5).toEpochDay(), task.dueEpochDay)
        assertNotNull("repeat rule must survive an edit", task.recurrenceRuleId)
        assertEquals(setOf(15), repository.reminderOffsets(DaymarkRepository.OWNER_TASK, id))
    }

    @Test fun bulkSeriesEditNeedsConfirmation() = runBlocking {
        val id = call("add_task", """{"title":"Standup","dueDate":"2027-01-04","recurrence":"WEEKDAYS"}""").string("task", "id")
        val pending = call("update_task", """{"taskId":"$id","title":"Daily standup","scope":"ALL"}""")
        assertEquals("CONFIRMATION_REQUIRED", pending.errorCode)
        assertEquals("Standup", database.taskDao().get(id)!!.title)
        val confirmed = call("confirm_action", """{"confirmationId":"${pending.string("confirmationId")}"}""")
        assertTrue(confirmed.compactJson(), confirmed.ok)
        assertEquals("Daily standup", database.taskDao().get(id)!!.title)
    }

    @Test fun deleteRequiresConfirmationAndCanBeUndone() = runBlocking {
        repository.saveNote(NoteEntity(title = "Grocery list", content = "milk"))
        val pending = call("delete_note", """{"titleQuery":"grocery"}""")
        assertEquals("CONFIRMATION_REQUIRED", pending.errorCode)
        assertEquals(1, database.noteDao().getAll().size)

        val confirmationId = pending.string("confirmationId")
        assertTrue(call("confirm_action", """{"confirmationId":"$confirmationId"}""").ok)
        assertTrue(database.noteDao().getAll().isEmpty())
        assertEquals("EXPIRED", call("confirm_action", """{"confirmationId":"$confirmationId"}""").errorCode)

        assertTrue(call("undo_last_action").ok)
        assertEquals("milk", database.noteDao().getAll().single().content)
        assertEquals("NOTHING_TO_UNDO", call("undo_last_action").errorCode)
    }

    @Test fun cancelledDeleteNeverRuns() = runBlocking {
        val id = call("add_event", """{"title":"Dentist","date":"2027-02-01","startTime":"09:00"}""").string("event", "id")
        val pending = call("delete_event", """{"eventId":"$id"}""")
        call("cancel_action", """{"confirmationId":"${pending.string("confirmationId")}"}""")
        assertEquals("EXPIRED", call("confirm_action", """{"confirmationId":"${pending.string("confirmationId")}"}""").errorCode)
        assertNotNull(database.eventDao().get(id))
    }

    @Test fun ambiguousTitleChangesNothing() = runBlocking {
        call("add_task", """{"title":"Read chapter 1"}""")
        call("add_task", """{"title":"Read chapter 2"}""")
        val result = call("complete_task", """{"titleQuery":"read chapter"}""")
        assertEquals("AMBIGUOUS", result.errorCode)
        assertTrue(database.taskDao().getAll().none { it.status == DaymarkRepository.STATUS_COMPLETED })
    }

    @Test fun moveEventAndAgendaShowsRepeats() = runBlocking {
        val id = call("add_event", """{"title":"Dentist","date":"2027-03-01","startTime":"10:00","endTime":"11:00"}""").string("event", "id")
        assertTrue(call("update_event", """{"titleQuery":"dentist","date":"2027-03-04"}""").ok)
        assertEquals(LocalDate.of(2027, 3, 4).toEpochDay(), database.eventDao().get(id)!!.startEpochDay)

        call("add_task", """{"title":"Water plants","dueDate":"2027-03-01","recurrence":"DAILY"}""")
        val agenda = call("get_agenda", """{"startDate":"2027-03-01","endDate":"2027-03-04"}""")
        val titles = agenda.json["items"].toString()
        assertEquals(4, Regex("Water plants").findAll(titles).count())
        assertTrue(titles.contains("Dentist"))
    }

    @Test fun concurrentRemindersCollapseToOne() = runBlocking {
        val tomorrow = LocalDate.now().plusDays(1)
        val results = (1..4).map {
            async { registry.execute("add_reminder", Json.parseToJsonElement("""{"title":"Call mom","date":"$tomorrow","time":"19:00"}""") as JsonObject) }
        }.awaitAll()
        assertTrue(results.all { it.ok })
        assertEquals(1, database.taskDao().getAll().size)
    }

    @Test fun userOnlyToolsAreHiddenFromModels() {
        val modelNames = registry.modelDefinitions().map { it.name }.toSet()
        assertFalse(UserOnlyTools.CONFIRM_ACTION in modelNames)
        assertFalse(UserOnlyTools.CANCEL_ACTION in modelNames)
        assertTrue("undo_last_action" in modelNames)
        assertNull(registry.definition("nope"))
        assertEquals(JsonPrimitive("UNKNOWN_TOOL"), call("nope").json["error"])
    }
}
