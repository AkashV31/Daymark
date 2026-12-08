package com.daymark.app.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daymark.app.DaymarkApplication
import com.daymark.app.ai.LlmToolExecution
import com.daymark.app.ai.LocalLlmClient
import com.daymark.app.ai.tools.ToolResult
import com.daymark.app.data.AiIntegrationConfig
import com.daymark.app.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCommandSheet(
    config: AiIntegrationConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as DaymarkApplication
    val client = remember(config.llmBaseUrl, config.llmModelName) {
        LocalLlmClient(app, config.llmBaseUrl, config.llmModelName)
    }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val conversation = remember { mutableStateListOf<ChatTimelineEntry>() }
    var input by remember { mutableStateOf("") }
    var requestRunning by remember { mutableStateOf(false) }
    val requestJob = remember { mutableStateOf<Job?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun cancelAndDismiss() {
        requestJob.value?.cancel()
        client.cancel()
        onDismiss()
    }

    LaunchedEffect(conversation.size) {
        if (conversation.isNotEmpty()) {
            listState.animateScrollToItem(conversation.lastIndex)
        }
    }

    DisposableEffect(client) {
        onDispose {
            requestJob.value?.cancel()
            client.cancel()
        }
    }

    ModalBottomSheet(
        onDismissRequest = ::cancelAndDismiss,
        sheetState = sheetState
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.9f).imePadding().padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Daymark AI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Runs on your local model · ${config.llmModelName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (conversation.isNotEmpty() && !requestRunning) {
                    IconButton(onClick = {
                        conversation.clear()
                        scope.launch { client.clearHistory() }
                    }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear conversation")
                    }
                }
                IconButton(onClick = ::cancelAndDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close assistant")
                }
            }
            AnimatedVisibility(visible = requestRunning, enter = fadeIn(Motion.fastTween()), exit = fadeOut(Motion.fastTween())) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (conversation.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "Ask about anything in Daymark, or tell it to add, move, or tidy up tasks, events, deadlines, notes, goals, projects, and courses.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                items(conversation, key = { it.id }) { entry ->
                    when (entry) {
                        is ChatTimelineEntry.Message -> {
                            val isUser = entry.isUser
                            Surface(
                                modifier = Modifier.fillMaxWidth().animateItem(),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        if (isUser) "You" else "Daymark",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(entry.text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        is ChatTimelineEntry.ToolDebugGroup -> {
                            ToolDebugGroupCard(
                                entry = entry,
                                modifier = Modifier.fillMaxWidth().animateItem()
                            )
                        }
                        is ChatTimelineEntry.Confirmation -> {
                            fun update(transform: (ChatTimelineEntry.Confirmation) -> ChatTimelineEntry.Confirmation) {
                                val index = conversation.indexOfFirst { it.id == entry.id }
                                if (index >= 0) conversation[index] = transform(conversation[index] as ChatTimelineEntry.Confirmation)
                            }
                            ConfirmationCard(
                                entry = entry,
                                modifier = Modifier.fillMaxWidth().animateItem(),
                                onResolve = { approve ->
                                    update { it.copy(state = ConfirmationState.WORKING) }
                                    scope.launch {
                                        val result = client.resolveConfirmation(entry.confirmationId, approve)
                                        val undo = (result.json["undoAvailable"] as? JsonPrimitive)?.booleanOrNull == true
                                        update {
                                            it.copy(
                                                state = when {
                                                    !approve -> ConfirmationState.CANCELLED
                                                    result.ok -> ConfirmationState.DONE
                                                    else -> ConfirmationState.FAILED
                                                },
                                                undoAvailable = approve && result.ok && undo,
                                                outcome = if (result.ok || !approve) null else resultMessage(result)
                                            )
                                        }
                                    }
                                },
                                onUndo = {
                                    update { it.copy(state = ConfirmationState.WORKING) }
                                    scope.launch {
                                        val result = client.undoLastAction()
                                        update {
                                            it.copy(
                                                state = if (result.ok) ConfirmationState.UNDONE else ConfirmationState.DONE,
                                                undoAvailable = !result.ok,
                                                outcome = if (result.ok) null else resultMessage(result)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Ask Daymark") },
                    placeholder = { Text("Remind me tomorrow at 7 PM to call mom") },
                    enabled = !requestRunning,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp)
                )
                IconButton(
                    onClick = {
                        val prompt = input.trim()
                        if (prompt.isNotEmpty() && !requestRunning) {
                            input = ""
                            conversation += ChatTimelineEntry.Message(isUser = true, text = prompt)
                            requestRunning = true
                            val debugGroupId = UUID.randomUUID().toString()
                            requestJob.value = scope.launch {
                                try {
                                    val answer = client.send(prompt) { execution ->
                                        withContext(Dispatchers.Main.immediate) {
                                            val existingIndex = conversation.indexOfFirst {
                                                it is ChatTimelineEntry.ToolDebugGroup && it.id == debugGroupId
                                            }
                                            if (existingIndex >= 0) {
                                                val current = conversation[existingIndex] as ChatTimelineEntry.ToolDebugGroup
                                                conversation[existingIndex] = current.copy(
                                                    executions = current.executions + execution
                                                )
                                            } else {
                                                conversation += ChatTimelineEntry.ToolDebugGroup(
                                                    id = debugGroupId,
                                                    executions = listOf(execution)
                                                )
                                            }
                                            confirmationFrom(execution.result)?.let { pending ->
                                                if (conversation.none { it is ChatTimelineEntry.Confirmation && it.confirmationId == pending.confirmationId }) {
                                                    conversation += pending
                                                }
                                            }
                                        }
                                    }
                                    conversation += ChatTimelineEntry.Message(isUser = false, text = answer)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    conversation += ChatTimelineEntry.Message(
                                        isUser = false,
                                        text = error.message ?: "The local model request failed."
                                    )
                                } finally {
                                    requestRunning = false
                                    requestJob.value = null
                                }
                            }
                        }
                    },
                    enabled = input.isNotBlank() && !requestRunning,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (requestRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(21.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send message")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolDebugGroupCard(entry: ChatTimelineEntry.ToolDebugGroup, modifier: Modifier = Modifier) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val failures = entry.executions.count { !it.result.ok }
    val counts = remember(entry.executions) {
        linkedMapOf<String, Int>().apply {
            entry.executions.forEach { put(it.name, (get(it.name) ?: 0) + 1) }
        }
    }
    val summary = counts.entries.joinToString(", ") { (name, count) ->
        if (count > 1) "$name ×$count" else name
    }
    val headerLabel = when {
        failures == 0 && entry.executions.size == 1 -> "1 Daymark tool ($summary)"
        failures == 0 -> "${entry.executions.size} Daymark tools ($summary)"
        entry.executions.size == 1 -> "1 tool failed ($summary)"
        else -> "$failures of ${entry.executions.size} tools failed ($summary)"
    }

    Surface(
        modifier = modifier.animateContentSize(Motion.standardTween()),
        shape = RoundedCornerShape(14.dp),
        color = if (failures > 0) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = if (expanded) "Hide debug logs" else "Show debug logs",
                    modifier = Modifier.size(18.dp),
                    tint = if (failures > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(
                    "$headerLabel · ${if (expanded) "Hide logs" else "Debug logs"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (failures > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(Motion.standardTween()) + fadeIn(Motion.fastTween()),
                exit = shrinkVertically(Motion.fastTween()) + fadeOut(Motion.fastTween())
            ) {
                SelectionContainer {
                    Column(
                        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        entry.executions.forEach { exec ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${if (exec.result.ok) "✓" else "✕"} ${exec.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (exec.result.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Text(
                                    "Arguments: ${prettyJson(exec.arguments)}\nResult: ${prettyJson(exec.result.compactJson())}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun prettyJson(raw: String): String = try {
    JSONObject(raw.trim().ifEmpty { "{}" }).toString(2)
} catch (_: JSONException) {
    raw
}

private sealed interface ChatTimelineEntry {
    val id: String

    data class Message(
        override val id: String = UUID.randomUUID().toString(),
        val isUser: Boolean,
        val text: String
    ) : ChatTimelineEntry

    data class ToolDebugGroup(
        override val id: String,
        val executions: List<LlmToolExecution>
    ) : ChatTimelineEntry

    data class Confirmation(
        override val id: String = UUID.randomUUID().toString(),
        val confirmationId: String,
        val summary: String,
        val state: ConfirmationState = ConfirmationState.PENDING,
        val undoAvailable: Boolean = false,
        val outcome: String? = null
    ) : ChatTimelineEntry
}

private enum class ConfirmationState { PENDING, WORKING, DONE, CANCELLED, FAILED, UNDONE }

private fun confirmationFrom(result: ToolResult): ChatTimelineEntry.Confirmation? {
    if (result.errorCode != "CONFIRMATION_REQUIRED") return null
    val id = (result.json["confirmationId"] as? JsonPrimitive)?.contentOrNull ?: return null
    val summary = (result.json["summary"] as? JsonPrimitive)?.contentOrNull ?: "Confirm this change."
    return ChatTimelineEntry.Confirmation(confirmationId = id, summary = summary)
}

private fun resultMessage(result: ToolResult): String =
    (result.json["message"] as? JsonPrimitive)?.contentOrNull ?: "Daymark could not complete that."

@Composable
private fun ConfirmationCard(
    entry: ChatTimelineEntry.Confirmation,
    onResolve: (Boolean) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.animateContentSize(Motion.standardTween()),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Needs your OK", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            Text(entry.summary, style = MaterialTheme.typography.bodyMedium)
            when (entry.state) {
                ConfirmationState.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onResolve(true) }) { Text("Confirm") }
                    OutlinedButton(onClick = { onResolve(false) }) { Text("Cancel") }
                }
                ConfirmationState.WORKING -> LinearProgressIndicator(Modifier.fillMaxWidth())
                ConfirmationState.DONE -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        entry.outcome ?: "Done.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (entry.undoAvailable) TextButton(onClick = onUndo) { Text("Undo") }
                }
                ConfirmationState.CANCELLED -> StatusLine("Cancelled. Nothing was changed.")
                ConfirmationState.UNDONE -> StatusLine("Undone. It's back.")
                ConfirmationState.FAILED -> Text(
                    entry.outcome ?: "That didn't work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun StatusLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
