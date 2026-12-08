package com.daymark.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolDebugSummaryTest {
    @Test
    fun detectsToolSuccessAndFailureResults() {
        assertTrue(ToolDebugSummary.isSuccessResult("""{"ok":true,"tasks":[]}"""))
        assertFalse(ToolDebugSummary.isSuccessResult("""{"ok":false,"error":"NOT_FOUND"}"""))
        assertFalse(ToolDebugSummary.isSuccessResult("not json"))
    }

    @Test
    fun formatsCollapsedAndExpandedSummaryHeaders() {
        val fourAdds = List(4) { index ->
            CompanionToolExecution("add_task", """{"title":"Task $index"}""", """{"ok":true}""")
        }
        assertEquals(
            "▸ 4 Daymark tools (add_task ×4) · Debug logs",
            ToolDebugSummary.formatHeader(fourAdds, expanded = false, actionLabel = "Debug logs")
        )
        assertEquals(
            "▾ 4 Daymark tools (add_task ×4) · Hide logs",
            ToolDebugSummary.formatHeader(fourAdds, expanded = true, actionLabel = "Hide logs")
        )

        val mixed = listOf(
            CompanionToolExecution("list_tasks", "{}", """{"ok":true}"""),
            CompanionToolExecution("complete_task", """{"titleQuery":"x"}""", """{"ok":false}""")
        )
        assertEquals(
            "▸ 1 of 2 tools failed (list_tasks, complete_task) · Debug logs",
            ToolDebugSummary.formatHeader(mixed, expanded = false, actionLabel = "Debug logs")
        )

        val awaitingConfirmation = listOf(
            CompanionToolExecution("search_notes", "{}", """{"ok":true}"""),
            CompanionToolExecution(
                "delete_note",
                """{"titleQuery":"Groceries"}""",
                """{"ok":false,"error":"CONFIRMATION_REQUIRED","confirmationId":"c1","summary":"Delete note"}"""
            )
        )
        assertEquals(
            "▸ 2 Daymark tools (search_notes, delete_note) · Debug logs",
            ToolDebugSummary.formatHeader(awaitingConfirmation, expanded = false, actionLabel = "Debug logs")
        )
    }

    @Test
    fun normalizesMarkdownBulletsToCleanBullets() {
        val input = "Open tasks:\n- Review notes\n  * Buy groceries\nDone."
        val expected = "Open tasks:\n• Review notes\n• Buy groceries\nDone."
        assertEquals(expected, ToolDebugSummary.normalizeBulletLines(input))
    }
}
