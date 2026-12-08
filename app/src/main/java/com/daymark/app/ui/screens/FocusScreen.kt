package com.daymark.app.ui.screens

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daymark.app.data.TaskEntity
import com.daymark.app.domain.focus.PomodoroPhase
import com.daymark.app.domain.focus.PomodoroRules
import com.daymark.app.ui.audio.FocusAudioController
import com.daymark.app.ui.components.ScreenHeader
import com.daymark.app.ui.components.SoftCard
import com.daymark.app.ui.components.TinyPill
import com.daymark.app.ui.formatDay
import com.daymark.app.ui.theme.Motion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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

    // Wall-clock end time for the running interval. Counting down with delay(1000) drifted and
    // stopped whenever you left this screen; deriving the remaining time from an end timestamp
    // keeps it accurate and lets time spent on other screens count.
    var endAtMillis by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(running, phase) {
        if (!running) {
            endAtMillis = 0L
            return@LaunchedEffect
        }
        if (endAtMillis == 0L) endAtMillis = System.currentTimeMillis() + remainingSeconds * 1_000L
        while (true) {
            val leftMillis = endAtMillis - System.currentTimeMillis()
            remainingSeconds = ((leftMillis + 999) / 1_000L).toInt().coerceAtLeast(0)
            if (leftMillis <= 0) break
            // Wake right as the displayed second changes.
            delay((leftMillis % 1_000L).let { if (it == 0L) 1_000L else it })
        }
        val transition = PomodoroRules.transitionAfterInterval(currentPhase, completedRounds, focusMinutes)
        endAtMillis = 0L
        completedRounds = transition.completedFocusRounds
        remainingSeconds = transition.remainingSeconds
        phase = transition.phase.name
    }

    DisposableEffect(running, currentPhase, musicEnabled, musicUri) {
        if (running && !currentPhase.isBreak && musicEnabled) audioController.play(musicUri)
        else audioController.stop()
        onDispose { audioController.stop() }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Focus", "One task, one quiet interval", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .padding(bottom = 92.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SoftCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                val editable = !running && currentPhase == PomodoroPhase.FOCUS
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(15, 25, 45, 60, 90).forEach { minutes ->
                            val isSelected = focusMinutes == minutes
                            val pillBg by animateColorAsState(
                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                animationSpec = Motion.fastTween(140),
                                label = "FocusPresetBg"
                            )
                            Surface(
                                onClick = {
                                    if (editable) {
                                        focusMinutes = minutes
                                        remainingSeconds = minutes * 60
                                    }
                                },
                                enabled = editable,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(9.dp),
                                color = pillBg,
                                border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null
                            ) {
                                Text(
                                    "${minutes}m",
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (editable && focusMinutes > PomodoroRules.MIN_FOCUS_MINUTES) {
                                    focusMinutes = (focusMinutes - PomodoroRules.FOCUS_STEP_MINUTES).coerceAtLeast(PomodoroRules.MIN_FOCUS_MINUTES)
                                    remainingSeconds = focusMinutes * 60
                                }
                            },
                            enabled = editable && focusMinutes > PomodoroRules.MIN_FOCUS_MINUTES,
                            modifier = Modifier.size(34.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease 5 minutes", modifier = Modifier.size(16.dp))
                            }
                        }
                        val range = (PomodoroRules.MAX_FOCUS_MINUTES - PomodoroRules.MIN_FOCUS_MINUTES).coerceAtLeast(1)
                        val animatedDurationRatio by animateFloatAsState(
                            targetValue = ((focusMinutes - PomodoroRules.MIN_FOCUS_MINUTES).toFloat() / range).coerceIn(0f, 1f),
                            animationSpec = Motion.fastTween(160),
                            label = "FocusLengthRatio"
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("INTERVAL LENGTH", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.9.sp)
                                Text("$focusMinutes min", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            LinearProgressIndicator(
                                progress = { animatedDurationRatio },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                        }
                        Surface(
                            onClick = {
                                if (editable && focusMinutes < PomodoroRules.MAX_FOCUS_MINUTES) {
                                    focusMinutes = (focusMinutes + PomodoroRules.FOCUS_STEP_MINUTES).coerceAtMost(PomodoroRules.MAX_FOCUS_MINUTES)
                                    remainingSeconds = focusMinutes * 60
                                }
                            },
                            enabled = editable && focusMinutes < PomodoroRules.MAX_FOCUS_MINUTES,
                            modifier = Modifier.size(34.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase 5 minutes", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            val totalPhaseSeconds = remember(currentPhase, focusMinutes) {
                when (currentPhase) {
                    PomodoroPhase.FOCUS -> focusMinutes * 60
                    PomodoroPhase.SHORT_BREAK -> PomodoroRules.SHORT_BREAK_MINUTES * 60
                    PomodoroPhase.LONG_BREAK -> PomodoroRules.LONG_BREAK_MINUTES * 60
                }.coerceAtLeast(1)
            }
            val phaseAccentColor by animateColorAsState(
                targetValue = if (currentPhase.isBreak) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                animationSpec = Motion.standardTween(300),
                label = "FocusPhaseAccent"
            )
            val animatedTimerFraction by animateFloatAsState(
                targetValue = (remainingSeconds.toFloat() / totalPhaseSeconds.toFloat()).coerceIn(0f, 1f),
                animationSpec = Motion.standardTween(350),
                label = "FocusTimerFraction"
            )
            val tickColor = MaterialTheme.colorScheme.outlineVariant
            Box(
                Modifier
                    .size(258.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize().padding(14.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = size.minDimension / 2f - 10.dp.toPx()
                    for (step in 0 until 12) {
                        val angleRad = (step * 30.0 - 90.0) * (PI / 180.0)
                        val inner = outerRadius - if (step % 3 == 0) 8.dp.toPx() else 4.dp.toPx()
                        drawLine(
                            color = tickColor.copy(alpha = if (step % 3 == 0) 0.9f else 0.55f),
                            start = Offset(
                                center.x + (inner * cos(angleRad)).toFloat(),
                                center.y + (inner * sin(angleRad)).toFloat()
                            ),
                            end = Offset(
                                center.x + (outerRadius * cos(angleRad)).toFloat(),
                                center.y + (outerRadius * sin(angleRad)).toFloat()
                            ),
                            strokeWidth = if (step % 3 == 0) 1.5.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    val stroke = 4.5.dp.toPx()
                    drawArc(
                        color = phaseAccentColor.copy(alpha = 0.14f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke)
                    )
                    drawArc(
                        color = phaseAccentColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedTimerFraction,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        currentPhase.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = phaseAccentColor,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "%02d:%02d".format(remainingSeconds / 60, remainingSeconds % 60),
                        style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (running) "Stay with this moment" else "Ready when you are",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { running = !running },
                    shape = RoundedCornerShape(14.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(7.dp))
                    Text(if (running) "Pause" else "Begin focus", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = {
                        running = false
                        phase = PomodoroPhase.FOCUS.name
                        remainingSeconds = focusMinutes * 60
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset timer")
                    Spacer(Modifier.size(5.dp))
                    Text("Reset", style = MaterialTheme.typography.labelLarge)
                }
            }

            SoftCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Working on", style = MaterialTheme.typography.titleMedium)
                    Box {
                        OutlinedButton(
                            onClick = { taskMenu = true },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !running,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(selectedTask?.title ?: "Choose a task (optional)", maxLines = 1)
                        }
                        DropdownMenu(expanded = taskMenu, onDismissRequest = { taskMenu = false }) {
                            DropdownMenuItem(text = { Text("No linked task") }, onClick = { selectedTaskId = ""; taskMenu = false })
                            tasks.filter { !it.archived && it.status != "COMPLETED" && it.status != "SKIPPED" }.take(100).forEach { task ->
                                DropdownMenuItem(text = { Text(task.title, maxLines = 1) }, onClick = {
                                    selectedTaskId = task.id
                                    // Don't change the length of an interval that's already running.
                                    if (!running) task.estimatedDurationMinutes?.let { duration ->
                                        focusMinutes = PomodoroRules.normalizeFocusMinutes(duration)
                                        if (currentPhase == PomodoroPhase.FOCUS) remainingSeconds = focusMinutes * 60
                                    }
                                    taskMenu = false
                                })
                            }
                        }
                    }
                    if (selectedTask != null) {
                        Text(
                            selectedTask.dueEpochDay?.let { "Due ${formatDay(it)}" } ?: "No due date",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { onCompleteTask(selectedTask.id); selectedTaskId = "" }) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text("Mark task complete")
                        }
                    }
                }
            }

            SoftCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)) {
                Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (musicUri == null) "Ambient focus music" else "Your focus track", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (running && !currentPhase.isBreak && musicEnabled) "Playing" else "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Switch(checked = musicEnabled, onCheckedChange = { musicEnabled = it })
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
                Text(
                    if (musicUri == null) "A soft, slow ambient chord generated on your device. No streaming or data connection."
                    else "Your selected audio plays on repeat during focus intervals.",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = if (musicUri == null) onChooseMusic else onUseAmbientMusic) {
                        Text(if (musicUri == null) "Choose audio" else "Use ambient track")
                    }
                }
            }
            TinyPill("$completedRounds ${if (completedRounds == 1) "focus interval" else "focus intervals"} completed")
        }
    }
}
