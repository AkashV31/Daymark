package com.daymark.app.ai.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ToolArgsTest {
    private fun args(json: String) = ToolArgs(Json.parseToJsonElement(json) as JsonObject)

    private fun assertInvalid(block: () -> Unit) {
        try {
            block()
            fail("Expected INVALID_ARGUMENT")
        } catch (failure: ToolFailure) {
            assertEquals("INVALID_ARGUMENT", failure.result.errorCode)
        }
    }

    @Test
    fun absentAndNullValuesReadAsNotProvided() {
        val parsed = args("""{"a": null}""")
        assertNull(parsed.text("a"))
        assertNull(parsed.int("missing"))
        assertNull(parsed.date("a"))
    }

    @Test
    fun parsesStrictDatesAndTimes() {
        val parsed = args("""{"d":"2026-02-28","t":"7:05","late":"23:59"}""")
        assertEquals(LocalDate.of(2026, 2, 28), parsed.date("d"))
        assertEquals(7 * 60 + 5, parsed.minuteOfDay("t"))
        assertEquals(23 * 60 + 59, parsed.minuteOfDay("late"))
        assertInvalid { args("""{"d":"2026-02-30"}""").date("d") }
        assertInvalid { args("""{"d":"2026-2-3"}""").date("d") }
        assertInvalid { args("""{"t":"24:00"}""").minuteOfDay("t") }
        assertInvalid { args("""{"t":"5pm"}""").minuteOfDay("t") }
    }

    @Test
    fun integersTolerateStringsAndWholeDoublesButRespectRanges() {
        assertEquals(30, args("""{"n":"30"}""").int("n"))
        assertEquals(30, args("""{"n":30.0}""").int("n"))
        assertInvalid { args("""{"n":30.5}""").int("n") }
        assertInvalid { args("""{"n":101}""").int("n", 0..100) }
    }

    @Test
    fun listsAcceptArraysOrCommaSeparatedStrings() {
        assertEquals(listOf("milk", "eggs"), args("""{"l":["milk"," eggs ",""]}""").stringList("l"))
        assertEquals(listOf("milk", "eggs"), args("""{"l":"milk, eggs"}""").stringList("l"))
        assertEquals(listOf(0, 15), args("""{"l":[0,"15"]}""").intList("l"))
        assertEquals(
            setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            args("""{"d":["mon","Thursday"]}""").weekdays("d")
        )
        assertInvalid { args("""{"d":["funday"]}""").weekdays("d") }
    }

    @Test
    fun enumsAreCaseInsensitive() {
        assertEquals("HIGH", args("""{"p":"high"}""").enum("p", listOf("LOW", "HIGH")))
        assertInvalid { args("""{"p":"urgent"}""").enum("p", listOf("LOW", "HIGH")) }
    }

    @Test
    fun wrongTypesAreRejected() {
        assertInvalid { args("""{"s":5}""").string("s") }
        assertInvalid { args("""{"b":"maybe"}""").bool("b") }
        assertTrue(args("""{"b":"yes"}""").bool("b")!!)
    }
}
