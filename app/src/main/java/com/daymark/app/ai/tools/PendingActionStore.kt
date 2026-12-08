package com.daymark.app.ai.tools

import java.util.UUID

/**
 * Holds destructive actions until a human confirms them, plus a short undo history.
 * Pure Kotlin with an injectable clock so expiry rules are unit-testable.
 */
class PendingActionStore(
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val maxEntries: Int = MAX_ENTRIES
) {
    class Pending(
        val id: String,
        val summary: String,
        val createdAtMillis: Long,
        val action: suspend () -> ToolResult
    )

    class Undo(
        val summary: String,
        val createdAtMillis: Long,
        val restore: suspend () -> Unit
    )

    private val lock = Any()
    private val pending = LinkedHashMap<String, Pending>()
    private val undoStack = ArrayDeque<Undo>()

    fun put(summary: String, action: suspend () -> ToolResult): Pending = synchronized(lock) {
        prune()
        val entry = Pending(UUID.randomUUID().toString(), summary, clock(), action)
        pending[entry.id] = entry
        while (pending.size > maxEntries) pending.remove(pending.keys.first())
        entry
    }

    /** Removes and returns a live pending action; null when unknown, used, or expired. */
    fun take(id: String): Pending? = synchronized(lock) {
        prune()
        pending.remove(id.trim())
    }

    fun discard(id: String): Boolean = synchronized(lock) { pending.remove(id.trim()) != null }

    fun pushUndo(summary: String, restore: suspend () -> Unit) = synchronized(lock) {
        prune()
        undoStack.addLast(Undo(summary, clock(), restore))
        while (undoStack.size > maxEntries) undoStack.removeFirst()
    }

    fun popUndo(): Undo? = synchronized(lock) {
        prune()
        undoStack.removeLastOrNull()
    }

    private fun prune() {
        val cutoff = clock() - ttlMillis
        pending.values.removeAll { it.createdAtMillis < cutoff }
        undoStack.removeAll { it.createdAtMillis < cutoff }
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 10 * 60 * 1000L
        private const val MAX_ENTRIES = 20
    }
}
