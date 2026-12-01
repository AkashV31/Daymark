package com.daymark.app.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daymark.app.DaymarkApplication
import com.daymark.app.ai.LlmToolExecution
import com.daymark.app.ai.LocalLlmClient
import com.daymark.app.data.AiIntegrationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val conversation = remember { mutableStateListOf<ConversationEntry>() }
    var input by remember { mutableStateOf("") }
    var requestRunning by remember { mutableStateOf(false) }
    val requestJob = remember { mutableStateOf<Job?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun cancelAndDismiss() {
        requestJob.value?.cancel()
        client.cancel()
        onDismiss()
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
                IconButton(onClick = ::cancelAndDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close assistant")
                }
            }
            if (requestRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (conversation.isEmpty()) {
                    item {
                        Text(
                            "Ask about your tasks, notes, agenda, deadlines, or goals.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                itemsIndexed(conversation, key = { index, entry -> "$index-${entry.role}" }) { _, entry ->
                    val isUser = entry.role == "You"
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                entry.role,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(entry.text, style = MaterialTheme.typography.bodyMedium)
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
                            conversation += ConversationEntry("You", prompt)
                            requestRunning = true
                            requestJob.value = scope.launch {
                                try {
                                    val answer = client.send(prompt) { execution ->
                                        conversation += execution.toConversationEntry()
                                    }
                                    conversation += ConversationEntry("Daymark", answer)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    conversation += ConversationEntry(
                                        "Daymark",
                                        error.message ?: "The local model request failed."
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

private data class ConversationEntry(val role: String, val text: String)

private suspend fun LlmToolExecution.toConversationEntry(): ConversationEntry =
    withContext(Dispatchers.Main.immediate) {
        ConversationEntry(
            role = "Tool · $name",
            text = "Arguments: $arguments\nResult: ${result.compactJson()}"
        )
    }
