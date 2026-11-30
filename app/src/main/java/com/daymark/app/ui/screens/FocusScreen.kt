package com.daymark.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import com.daymark.app.data.TaskEntity
import com.daymark.app.domain.focus.PomodoroPhase
import com.daymark.app.domain.focus.PomodoroRules
import com.daymark.app.ui.audio.FocusAudioController
import com.daymark.app.ui.components.ScreenHeader
import com.daymark.app.ui.components.SoftCard
import com.daymark.app.ui.formatDay
import kotlinx.coroutines.delay

@Composable
fun FocusScreen(
    tasks: List<TaskEntity>,
    musicUri: Uri?,
    onBack: () -> Unit,
    onCompleteTask: (String) -> Unit,
    onChooseMusic: () -> Unit,
    onUseAmbientMusic: () -> Unit
) {
    var focusMinutes by rememberSaveable { mutableIntStateOf(PomodoroRules.DEFAULT_FOCUS_MINUTES) }
    var phase by rememberSaveable { mutableStateOf(PomodoroPhase.FOCUS.name) }
    var remainingSeconds by rememberSaveable { mutableIntStateOf(PomodoroRules.DEFAULT_FOCUS_MINUTES * 60) }
    var running by rememberSaveable { mutableStateOf(false) }
    var completedRounds by rememberSaveable { mutableIntStateOf(0) }
    var selectedTaskId by rememberSaveable { mutableStateOf("") }
    var musicEnabled by rememberSaveable { mutableStateOf(true) }
    var taskMenu by remember { mutableStateOf(false) }
    val currentPhase = PomodoroPhase.entries.firstOrNull { it.name == phase } ?: PomodoroPhase.FOCUS
    val selectedTask = tasks.firstOrNull { it.id == selectedTaskId && !it.archived }
    val context = LocalContext.current
    val audioController = remember(context) { FocusAudioController(context) }

    LaunchedEffect(running, phase) {
        while (running && remainingSeconds > 0) {
            delay(1_000L)
            if (running) remainingSeconds--
        }
        if (running && remainingSeconds <= 0) {
            val transition = PomodoroRules.transitionAfterInterval(currentPhase, completedRounds, focusMinutes)
            phase = transition.phase.name
            remainingSeconds = transition.remainingSeconds
            completedRounds = transition.completedFocusRounds
        }
    }

    DisposableEffect(running, currentPhase, musicEnabled, musicUri) {
        if (running && !currentPhase.isBreak && musicEnabled) audioController.play(musicUri)
        else audioController.stop()
        onDispose { audioController.stop() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Focus", "One task, one quiet interval", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 92.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(25, 50, 90).forEach { minutes ->
                    FilterChip(
                        selected = focusMinutes == minutes,
                        onClick = {
                            if (!running && currentPhase == PomodoroPhase.FOCUS) {
                                focusMinutes = minutes
                                remainingSeconds = minutes * 60
                            }
                        },
                        label = { Text("$minutes min") },
                        enabled = !running && currentPhase == PomodoroPhase.FOCUS
                    )
                }
            }
            Text("Session length · $focusMinutes min", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = focusMinutes.toFloat(),
                onValueChange = { value ->
                    focusMinutes = (value / 5).toInt() * 5
                    if (!running && currentPhase == PomodoroPhase.FOCUS) remainingSeconds = focusMinutes * 60
                },
                valueRange = PomodoroRules.MIN_FOCUS_MINUTES.toFloat()..PomodoroRules.MAX_FOCUS_MINUTES.toFloat(),
                steps = PomodoroRules.MAX_FOCUS_MINUTES / PomodoroRules.FOCUS_STEP_MINUTES - 2,
                enabled = !running && currentPhase == PomodoroPhase.FOCUS
            )

            Box(
                Modifier.size(250.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .08f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(currentPhase.label.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.5.sp)
                    Spacer(Modifier.height(9.dp))
                    Text("%02d:%02d".format(remainingSeconds / 60, remainingSeconds % 60), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Light)
                    Text(if (running) "Stay with this moment" else "Ready when you are", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { running = !running }, shape = RoundedCornerShape(16.dp), modifier = Modifier.height(52.dp)) {
                    Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(7.dp))
                    Text(if (running) "Pause" else "Begin focus")
                }
                OutlinedButton(onClick = {
                    running = false
                    phase = PomodoroPhase.FOCUS.name
                    remainingSeconds = focusMinutes * 60
                }, shape = RoundedCornerShape(16.dp), modifier = Modifier.height(52.dp)) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset timer")
                    Spacer(Modifier.size(5.dp)); Text("Reset")
                }
            }

            SoftCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Working on", style = MaterialTheme.typography.titleSmall)
                    Box {
                        OutlinedButton(onClick = { taskMenu = true }, modifier = Modifier.fillMaxWidth(), enabled = !running) {
                            Text(selectedTask?.title ?: "Choose a task (optional)", maxLines = 1)
                        }
                        DropdownMenu(expanded = taskMenu, onDismissRequest = { taskMenu = false }) {
                            DropdownMenuItem(text = { Text("No linked task") }, onClick = { selectedTaskId = ""; taskMenu = false })
                            tasks.filter { !it.archived && it.status != "COMPLETED" && it.status != "SKIPPED" }.take(100).forEach { task ->
                            DropdownMenuItem(text = { Text(task.title, maxLines = 1) }, onClick = {
                                selectedTaskId = task.id
                                task.estimatedDurationMinutes?.let { duration ->
                                    focusMinutes = PomodoroRules.normalizeFocusMinutes(duration)
                                    if (currentPhase == PomodoroPhase.FOCUS) remainingSeconds = focusMinutes * 60
                                }
                                taskMenu = false
                            })
                            }
                        }
                    }
                    if (selectedTask != null) {
                        Text(selectedTask.dueEpochDay?.let { "Due ${formatDay(it)}" } ?: "No due date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onCompleteTask(selectedTask.id); selectedTaskId = "" }) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Text("Mark task complete")
                        }
                    }
                }
            }

            SoftCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (musicUri == null) "Ambient focus music" else "Your focus track", style = MaterialTheme.typography.titleSmall)
                        Text(if (running && !currentPhase.isBreak && musicEnabled) "Playing" else "Paused", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Switch(checked = musicEnabled, onCheckedChange = { musicEnabled = it })
                }
                Text(if (musicUri == null) "A soft, slow ambient chord generated on your device. No streaming or data connection." else "Your selected audio plays on repeat during focus intervals.", modifier = Modifier.padding(start = 16.dp, end = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = if (musicUri == null) onChooseMusic else onUseAmbientMusic) {
                        Text(if (musicUri == null) "Choose audio" else "Use ambient track")
                    }
                }
            }
            Text("$completedRounds ${if (completedRounds == 1) "focus interval" else "focus intervals"} completed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
