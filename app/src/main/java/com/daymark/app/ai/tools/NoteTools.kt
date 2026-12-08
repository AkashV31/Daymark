package com.daymark.app.ai.tools

import com.daymark.app.data.NoteEntity
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive

private const val DEDUPE_WINDOW_MILLIS = 60_000L

private val NOTE_REF = listOf(
    ToolParameter("noteId", "string", "Note ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the note title (when no ID).")
)
private val NOTE_LINKS = listOf(
    ToolParameter("project", "string", "Project name or ID (\"\" to unlink)."),
    ToolParameter("goal", "string", "Goal name or ID (\"\" to unlink)."),
    ToolParameter("course", "string", "Course name or ID (\"\" to unlink).")
)

internal fun noteTools(ctx: ToolContext): List<DaymarkToolDefinition> = listOf(
    DaymarkToolDefinition(
        name = "search_notes",
        description = "Find notes by words in the title or body. Leave query empty for the most recent notes (pinned first).",
        parameters = listOf(
            ToolParameter("query", "string", "Text to search for."),
            ToolParameter("limit", "integer", "Max results, 1-50. Default 20.")
        )
    ) { args -> searchNotes(ctx, args) },
    DaymarkToolDefinition(
        name = "create_note",
        description = "Save a note. Can pin it and link it to a project, goal, or course.",
        parameters = listOf(
            ToolParameter("title", "string", "Note title."),
            ToolParameter("content", "string", "Note body."),
            ToolParameter("pinned", "boolean", "Pin to the top.")
        ) + NOTE_LINKS
    ) { args -> createNote(ctx, args) },
    DaymarkToolDefinition(
        name = "update_note",
        description = "Edit a note: rename, replace the body, append text, or pin/unpin.",
        parameters = NOTE_REF + listOf(
            ToolParameter("title", "string", "New title."),
            ToolParameter("content", "string", "Replace the whole body with this."),
            ToolParameter("append", "string", "Add this text to the end of the body."),
            ToolParameter("pinned", "boolean", "Pin or unpin.")
        ) + NOTE_LINKS
    ) { args -> updateNote(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_note",
        description = "Delete a note (needs the user's confirmation; can be undone).",
        parameters = NOTE_REF
    ) { args -> deleteNote(ctx, args) }
)

private suspend fun searchNotes(ctx: ToolContext, args: ToolArgs): ToolResult {
    val query = args.text("query")
    val limit = args.int("limit", 1..ToolContext.MAX_LIST_LIMIT) ?: ToolContext.DEFAULT_LIST_LIMIT
    val notes = ctx.io {
        if (query == null) {
            ctx.database.noteDao().getAll().filter { !it.archived }
                .sortedWith(compareByDescending<NoteEntity> { it.isPinned }.thenByDescending { it.updatedAtMillis })
        } else {
            ctx.database.noteDao().search(query)
        }
    }
    return ToolResult.success(
        mapOf(
            "total" to JsonPrimitive(notes.size),
            "notes" to ctx.jsonList(notes.take(limit)) { ctx.noteJson(it) }
        )
    )
}

private suspend fun createNote(ctx: ToolContext, args: ToolArgs): ToolResult {
    val title = args.text("title").orEmpty()
    val content = args.string("content").orEmpty()
    if (title.isBlank() && content.isBlank()) invalidArgument("title/content", "provide a title or note content.")
    val note = NoteEntity(
        title = title,
        content = content,
        isPinned = args.bool("pinned") == true,
        linkedProjectId = ctx.resolveLink(args, "project").applyTo(null),
        linkedGoalId = ctx.resolveLink(args, "goal").applyTo(null),
        linkedCourseId = ctx.resolveLink(args, "course").applyTo(null)
    )
    return ctx.createMutex.withLock {
        val now = System.currentTimeMillis()
        val duplicate = ctx.io { ctx.database.noteDao().getAll() }.firstOrNull {
            !it.archived && it.title.trim() == title && it.content == content &&
                now - it.createdAtMillis in 0..DEDUPE_WINDOW_MILLIS
        }
        if (duplicate != null) {
            return@withLock ToolResult.success(
                mapOf("deduplicated" to JsonPrimitive(true), "note" to ctx.noteJson(duplicate, includeContent = false))
            )
        }
        ctx.io { ctx.repository.saveNote(note) }
        ToolResult.success(
            mapOf(
                "noteId" to JsonPrimitive(note.id),
                "title" to JsonPrimitive(ctx.noteTitle(note)),
                "note" to ctx.noteJson(note, includeContent = false)
            )
        )
    }
}

private suspend fun updateNote(ctx: ToolContext, args: ToolArgs): ToolResult {
    val note = ctx.resolveNote(args)
    val replaced = args.string("content") ?: note.content
    val appended = args.string("append")?.takeIf(String::isNotBlank)?.let { extra ->
        if (replaced.isBlank()) extra else "${replaced.trimEnd()}\n$extra"
    } ?: replaced
    val updated = note.copy(
        title = args.string("title")?.trim() ?: note.title,
        content = appended,
        isPinned = args.bool("pinned") ?: note.isPinned,
        linkedProjectId = ctx.resolveLink(args, "project").applyTo(note.linkedProjectId),
        linkedGoalId = ctx.resolveLink(args, "goal").applyTo(note.linkedGoalId),
        linkedCourseId = ctx.resolveLink(args, "course").applyTo(note.linkedCourseId)
    )
    ctx.io { ctx.repository.saveNote(updated) }
    return ToolResult.success(mapOf("note" to ctx.noteJson(updated, includeContent = false)))
}

private suspend fun deleteNote(ctx: ToolContext, args: ToolArgs): ToolResult {
    val note = ctx.resolveNote(args)
    return ctx.requireConfirmation("Delete note \"${ctx.noteTitle(note)}\".") {
        val snapshot = ctx.io { ctx.repository.deleteNote(note.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That note no longer exists.")
        ctx.actions.pushUndo("Restore note \"${ctx.noteTitle(note)}\"") {
            ctx.io { ctx.repository.restoreNote(snapshot) }
        }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(ctx.noteTitle(note)), "undoAvailable" to JsonPrimitive(true)))
    }
}
