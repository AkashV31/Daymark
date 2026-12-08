package com.daymark.app.ai.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveByIdOrTitleTest {
    private data class Item(val id: String, val title: String)

    private val items = listOf(
        Item("1", "Physics"),
        Item("2", "Physics Lab"),
        Item("3", "Buy groceries"),
        Item("4", "Call Mom")
    )

    private fun resolve(id: String? = null, query: String? = null) =
        resolveByIdOrTitle(items, id, query, Item::id, Item::title)

    @Test
    fun exactIdWins() {
        assertEquals(Resolution.Found(items[1]), resolve(id = "2", query = "groceries"))
    }

    @Test
    fun titleWordsMatchRegardlessOfCaseAndOrder() {
        assertEquals(Resolution.Found(items[3]), resolve(query = "mom CALL"))
    }

    @Test
    fun exactTitlePreferredWhenSeveralContainTheWords() {
        assertEquals(Resolution.Found(items[0]), resolve(query = "physics"))
    }

    @Test
    fun ambiguousWhenNoExactTitle() {
        val more = items + Item("5", "Physics homework")
        val result = resolveByIdOrTitle(more, null, "physics h", Item::id, Item::title)
        assertTrue(result is Resolution.NotFound)
        val ambiguous = resolveByIdOrTitle(
            listOf(Item("a", "Physics Lab report"), Item("b", "Physics Lab quiz")),
            null, "physics lab", Item::id, Item::title
        )
        assertTrue(ambiguous is Resolution.Ambiguous)
    }

    @Test
    fun titlePassedAsIdStillResolves() {
        assertEquals(Resolution.Found(items[2]), resolve(id = "groceries"))
    }

    @Test
    fun noMatchIsNotFound() {
        assertTrue(resolve(query = "dentist") is Resolution.NotFound)
        assertTrue(resolve() is Resolution.NotFound)
    }
}
