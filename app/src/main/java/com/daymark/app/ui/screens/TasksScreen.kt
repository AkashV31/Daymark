package com.daymark.app.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daymark.app.data.TaskEntity
import com.daymark.app.data.UserPreferencesEntity
import com.daymark.app.ui.components.EmptyState
import com.daymark.app.ui.components.ScreenHeader
import com.daymark.app.ui.components.SoftCard
import com.daymark.app.ui.components.TaskRow
import com.daymark.app.ui.rememberDaymarkNow
import com.daymark.app.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class TaskFilter(val label: String) {
    FOCUS("Focus"),
    TODAY("Today"),
    UPCOMING("Upcoming"),
    OVERDUE("Overdue"),
    ANYTIME("Anytime"),
    COMPLETED("Completed"),
    ALL("All")
}

private data class TaskProjection(val tasks: List<TaskEntity>, val counts: Map<TaskFilter, Int>)

private fun projectTasks(tasks: List<TaskEntity>, filter: TaskFilter, today: Long): TaskProjection {
    val open = tasks.filter { !it.archived && it.status != "COMPLETED" && it.status != "SKIPPED" }
    val completed = tasks.filter { !it.archived && it.status == "COMPLETED" }
    val counts = mapOf(
        TaskFilter.FOCUS to open.count { it.dueEpochDay != null && it.dueEpochDay <= today },
        TaskFilter.TODAY to open.count { it.dueEpochDay == today },
        TaskFilter.UPCOMING to open.count { it.dueEpochDay != null && it.dueEpochDay > today },
        TaskFilter.OVERDUE to open.count { it.dueEpochDay != null && it.dueEpochDay < today },
        TaskFilter.ANYTIME to open.count { it.dueEpochDay == null },
        TaskFilter.COMPLETED to completed.size,
        TaskFilter.ALL to open.size + completed.size
    )
    val filtered = when (filter) {
        TaskFilter.FOCUS -> open.filter { it.dueEpochDay != null && it.dueEpochDay <= today }
            .sortedWith(
                compareBy<TaskEntity> { it.dueEpochDay }
                    .thenByDescending { it.priorityRank() }
                    .thenBy { it.dueMinuteOfDay ?: Int.MAX_VALUE }
            )
        TaskFilter.TODAY -> open.filter { it.dueEpochDay == today }.sortedWith(taskSort())
        TaskFilter.UPCOMING -> open.filter { it.dueEpochDay != null && it.dueEpochDay > today }.sortedWith(taskSort())
        TaskFilter.OVERDUE -> open.filter { it.dueEpochDay != null && it.dueEpochDay < today }.sortedWith(taskSort())
        TaskFilter.ANYTIME -> open.filter { it.dueEpochDay == null }
        TaskFilter.COMPLETED -> completed.sortedByDescending { it.completedAtMillis }
        TaskFilter.ALL -> (open + completed).sortedWith(taskSort())
    }
    return TaskProjection(filtered, counts)
}

@Composable
fun TasksScreen(
    tasks: List<TaskEntity>,
    preferences: UserPreferencesEntity,
    onSearch: () -> Unit,
    onAskAi: (() -> Unit)? = null,
    onOpenTask: (TaskEntity) -> Unit,
    onToggleTask: (TaskEntity) -> Unit,
    onCreateTask: () -> Unit,
    onDeleteTask: ((TaskEntity) -> Unit)? = null
) {
    var selected by rememberSaveable { mutableStateOf(TaskFilter.FOCUS.name) }
    val filter = TaskFilter.entries.firstOrNull { it.name == selected } ?: TaskFilter.TODAY
    val today = rememberDaymarkNow().toLocalDate().toEpochDay()
    // First result is computed immediately so opening the tab doesn't flash the empty state;
    // later updates are recomputed off the main thread.
    var projection by remember { mutableStateOf(projectTasks(tasks, filter, today)) }
    LaunchedEffect(tasks, filter, today) {
        projection = withContext(Dispatchers.Default) { projectTasks(tasks, filter, today) }
    }
    val filtered = projection.tasks
    val filterCounts = projection.counts

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Tasks", "A clear view of what’s in motion", onSearch = onSearch, onAskAi = onAskAi)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TaskFilter.entries.forEach { item ->
                val isSelected = filter == item
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surface,
                    animationSpec = Motion.fastTween(140),
                    label = "FilterBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                    animationSpec = Motion.fastTween(140),
                    label = "FilterBorder"
                )
                Surface(
                    onClick = { selected = item.name },
                    shape = RoundedCornerShape(10.dp),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Text(
                        "${item.label} · ${filterCounts[item] ?: 0}",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        SoftCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp),
            shape = RoundedCornerShape(18.dp)
        ) {
            Crossfade(
                targetState = filtered.isEmpty(),
                animationSpec = Motion.fastTween(140),
                label = "TasksEmptySwitch"
            ) { isEmpty ->
                if (isEmpty) {
                    EmptyState(
                        title = when (filter) {
                            TaskFilter.FOCUS -> "Nothing needs your attention."
                            TaskFilter.TODAY -> "Your day is clear."
                            TaskFilter.UPCOMING -> "Nothing scheduled ahead."
                            TaskFilter.OVERDUE -> "No overdue tasks."
                            TaskFilter.ANYTIME -> "No unscheduled tasks."
                            TaskFilter.COMPLETED -> "Completed tasks will live here."
                            TaskFilter.ALL -> "Your task list is ready."
                        },
                        message = when (filter) {
                            TaskFilter.FOCUS -> "You’re clear for now. Today’s tasks and overdue items will collect here."
                            TaskFilter.TODAY -> "Give something important a place in today."
                            TaskFilter.UPCOMING -> "Tasks with a future date will appear here."
                            TaskFilter.OVERDUE -> "Anything unfinished stays visible here without judgment."
                            TaskFilter.ANYTIME -> "Keep flexible tasks here until you’re ready to schedule them."
                            TaskFilter.COMPLETED -> "Your completed history stays on this device."
                            TaskFilter.ALL -> "Start with a task, then add a date or reminder when it helps."
                        },
                        modifier = Modifier.fillMaxSize(),
                        actionLabel = if (filter == TaskFilter.COMPLETED || filter == TaskFilter.OVERDUE) null else "Add a task",
                        onAction = if (filter == TaskFilter.COMPLETED || filter == TaskFilter.OVERDUE) null else onCreateTask
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 96.dp)
                    ) {
                        item(key = "header_summary") {
                            Column {
                                Text(
                                    when (filter) {
                                        TaskFilter.FOCUS -> "FOCUS · ${filtered.size} ${if (filtered.size == 1) "TASK" else "TASKS"}"
                                        TaskFilter.TODAY -> "TODAY · ${filtered.size} ${if (filtered.size == 1) "TASK" else "TASKS"}"
                                        TaskFilter.UPCOMING -> "UPCOMING · ${filtered.size}"
                                        TaskFilter.OVERDUE -> "OVERDUE · ${filtered.size}"
                                        TaskFilter.ANYTIME -> "WITHOUT A DATE · ${filtered.size}"
                                        TaskFilter.COMPLETED -> "COMPLETED · ${filtered.size}"
                                        TaskFilter.ALL -> "ALL TASKS · ${filtered.size}"
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (filter == TaskFilter.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    letterSpacing = 1.sp
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                )
                            }
                        }
                        itemsIndexed(filtered, key = { _, task -> task.id }) { index, task ->
                            TaskRow(
                                task = task,
                                use24HourClock = preferences.use24HourClock,
                                onToggle = { onToggleTask(task) },
                                onOpen = { onOpenTask(task) },
                                onDelete = onDeleteTask?.let { { it(task) } },
                                modifier = Modifier.animateItem().padding(horizontal = 2.dp, vertical = 2.dp)
                            )
                            if (index < filtered.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 52.dp, end = 10.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun taskSort(): Comparator<TaskEntity> = compareBy<TaskEntity> { it.dueEpochDay == null }
    .thenBy { it.dueEpochDay ?: Long.MAX_VALUE }
    .thenByDescending { it.priorityRank() }
    .thenBy { it.dueMinuteOfDay ?: Int.MAX_VALUE }

private fun TaskEntity.priorityRank(): Int = when (priority) {
    "CRITICAL" -> 4
    "HIGH" -> 3
    "NORMAL" -> 2
    else -> 1
}
