package com.daymark.app.ai.tools

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingActionStoreTest {
    private var now = 1_000_000L
    private val store = PendingActionStore(clock = { now }, ttlMillis = 60_000L)

    @Test
    fun pendingActionRunsOnceOnly() = runTest {
        var runs = 0
        val pending = store.put("Delete note") { runs++; ToolResult.success() }
        val taken = store.take(pending.id)
        assertNotNull(taken)
        taken!!.action()
        assertEquals(1, runs)
        assertNull(store.take(pending.id))
    }

    @Test
    fun unknownAndExpiredIdsAreRejected() {
        assertNull(store.take("nope"))
        val pending = store.put("Delete task") { ToolResult.success() }
        now += 60_001L
        assertNull(store.take(pending.id))
    }

    @Test
    fun discardPreventsLaterConfirmation() {
        val pending = store.put("Delete event") { ToolResult.success() }
        assertTrue(store.discard(pending.id))
        assertNull(store.take(pending.id))
        assertFalse(store.discard(pending.id))
    }

    @Test
    fun undoIsLastInFirstOutAndExpires() = runTest {
        val restored = mutableListOf<String>()
        store.pushUndo("first") { restored += "first" }
        store.pushUndo("second") { restored += "second" }
        store.popUndo()!!.restore()
        assertEquals(listOf("second"), restored)
        now += 60_001L
        assertNull(store.popUndo())
    }
}
