package com.daymark.app.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daymark.app.data.CourseEntity
import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.GoalActivityEntity
import com.daymark.app.data.GoalEntity
import com.daymark.app.data.ProjectEntity
import com.daymark.app.data.TaskCompletionEntity
import com.daymark.app.data.TaskEntity
import com.daymark.app.domain.CompletionInsights
import com.daymark.app.ui.formatDay
import com.daymark.app.ui.rememberDaymarkNow
import com.daymark.app.ui.remainingLabel
import com.daymark.app.ui.MoreDestination
import com.daymark.app.ui.components.EmptyState
import com.daymark.app.ui.components.ScreenHeader
import com.daymark.app.ui.components.SectionHeading
import com.daymark.app.ui.components.SoftCard
import com.daymark.app.ui.components.TinyPill
import com.daymark.app.ui.theme.Motion
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MoreHubScreen(onOpen: (MoreDestination) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 6.dp)) {
                Text("More of your day", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(4.dp))
                Text("Keep your plans, learning and settings in one quiet place.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            }
        }
        item { SectionHeading("Plan & focus") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MoreDestinationTile(
                    "Focus timer", "Pomodoro sessions and ambient audio", Icons.Rounded.Timer,
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f)
                ) { onOpen(MoreDestination.FOCUS) }
                MoreDestinationTile(
                    "Goals", "Outcomes you’re moving toward", Icons.Rounded.Flag,
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f)
                ) { onOpen(MoreDestination.GOALS) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MoreDestinationTile(
                    "Projects", "Plans with more than one step", Icons.Rounded.WorkOutline,
                    MaterialTheme.colorScheme.secondary, Modifier.weight(1f)
                ) { onOpen(MoreDestination.PROJECTS) }
                MoreDestinationTile(
                    "Deadlines", "Important dates to keep in view", Icons.Rounded.CalendarMonth,
                    MaterialTheme.colorScheme.error, Modifier.weight(1f)
                ) { onOpen(MoreDestination.DEADLINES) }
            }
        }
        item { SectionHeading("Learn & reflect") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MoreDestinationTile(
                    "Learning", "Courses and skill-building", Icons.AutoMirrored.Rounded.MenuBook,
                    MaterialTheme.colorScheme.tertiary, Modifier.weight(1f)
                ) { onOpen(MoreDestination.COURSES) }
                MoreDestinationTile(
                    "Insights", "Patterns in your progress", Icons.Rounded.Insights,
                    MaterialTheme.colorScheme.primary, Modifier.weight(1f)
                ) { onOpen(MoreDestination.INSIGHTS) }
            }
        }
        item { SectionHeading("App") }
        item { MoreDestinationCard("Settings & backup", "Appearance, reminders, backups and integrations", Icons.Rounded.Settings, MaterialTheme.colorScheme.outline) { onOpen(MoreDestination.SETTINGS) } }
        item {
            SoftCard(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(11.dp))
                    Column {
                        Text("Private by default", style = MaterialTheme.typography.titleSmall)
                        Text("Your planner data stays on this device. AI access (in-app assistant, companion app, MCP bridge) is off until you turn it on, and the MCP bridge stays on this phone unless you allow Wi-Fi access.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreDestinationTile(
    title: String,
    detail: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SoftCard(modifier = modifier, shape = RoundedCornerShape(20.dp), onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(tint.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Open $title", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MoreDestinationCard(title: String, detail: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit) {
    SoftCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint)
            }
            Spacer(Modifier.size(13.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Open $title", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
fun GoalsScreen(
    goals: List<GoalEntity>,
    activities: List<GoalActivityEntity>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (GoalEntity) -> Unit,
    onDelete: ((GoalEntity) -> Unit)? = null
) {
    val today = rememberDaymarkNow().toLocalDate().toEpochDay()
    val activityDaysByGoal = remember(activities) {
        activities.groupBy { it.goalId }
            .mapValues { (_, rows) -> rows.mapTo(mutableSetOf()) { it.activityEpochDay } }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Goals", "Something worth moving toward", onBack = onBack)
        if (goals.isEmpty()) {
            EmptyState("Define something worth moving toward.", "Goals can be milestones, intentions or longer outcomes—not just numbers.", modifier = Modifier.weight(1f), actionLabel = "Create a goal", onAction = onAdd, symbol = "✧")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 6.dp, 18.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                item { SectionHeading("In motion", "New goal", onAdd) }
                items(goals, key = { it.id }) { goal ->
                    val streak = goalStreak(activityDaysByGoal[goal.id].orEmpty(), today)
                    SoftCard(modifier = Modifier.fillMaxWidth().animateItem(), shape = RoundedCornerShape(23.dp), onClick = { onOpen(goal) }) {
                        Column(Modifier.padding(17.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .11f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                }
                                Spacer(Modifier.size(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(goal.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(goal.targetEpochDay?.let { "Target ${formatDay(it)}" } ?: "No target date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${goal.progress}%", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                if (onDelete != null) {
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(onClick = { onDelete(goal) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete goal", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(13.dp))
                            val animatedGoalProgress by animateFloatAsState(
                                targetValue = goal.progress.coerceIn(0, 100) / 100f,
                                animationSpec = Motion.standardTween(420),
                                label = "GoalProgressBar"
                            )
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { animatedGoalProgress },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = .11f)
                            )
                            Row(Modifier.padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TinyPill(if (streak == 0) "Ready when you are" else "$streak active ${if (streak == 1) "day" else "days"}")
                                Text("Tap to adjust progress", modifier = Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectsScreen(
    projects: List<ProjectEntity>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (ProjectEntity) -> Unit,
    onDelete: ((ProjectEntity) -> Unit)? = null
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Projects", "Plans with more than one step", onBack = onBack)
        if (projects.isEmpty()) {
            EmptyState("Start with the next small step.", "Projects keep related tasks and milestones together, without adding project-management overhead.", modifier = Modifier.weight(1f), actionLabel = "Create a project", onAction = onAdd, symbol = "⌁")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 6.dp, 18.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { SectionHeading("Your projects", "New project", onAdd) }
                items(projects, key = { it.id }) { project ->
                    SoftCard(modifier = Modifier.fillMaxWidth().animateItem(), shape = RoundedCornerShape(21.dp), onClick = { onOpen(project) }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.secondary.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            }
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(project.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(project.targetEpochDay?.let { "Target ${formatDay(it)}" } ?: project.description.ifBlank { "In progress" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TinyPill(project.status.lowercase().replaceFirstChar { it.titlecase() })
                            if (onDelete != null) {
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = { onDelete(project) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete project", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CoursesScreen(
    courses: List<CourseEntity>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (CourseEntity) -> Unit,
    onDelete: ((CourseEntity) -> Unit)? = null
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Learning", "Courses, skills and programs", onBack = onBack)
        if (courses.isEmpty()) {
            EmptyState("Your learning space is ready.", "Keep an online course, certification or self-learning plan here. It works just as well offline.", modifier = Modifier.weight(1f), actionLabel = "Add a course", onAction = onAdd, symbol = "⌑")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 6.dp, 18.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { SectionHeading("Learning in progress", "Add course", onAdd) }
                items(courses, key = { it.id }) { course ->
                    SoftCard(modifier = Modifier.fillMaxWidth().animateItem(), shape = RoundedCornerShape(21.dp), onClick = { onOpen(course) }) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(42.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                }
                                Spacer(Modifier.size(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(course.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOf(course.platform, course.category).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Self-paced learning" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Text("${course.progress}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                if (onDelete != null) {
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(onClick = { onDelete(course) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete course", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            val animatedCourseProgress by animateFloatAsState(
                                targetValue = course.progress.coerceIn(0, 100) / 100f,
                                animationSpec = Motion.standardTween(420),
                                label = "CourseProgressBar"
                            )
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { animatedCourseProgress },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = .12f)
                            )
                            course.targetEpochDay?.let { Text("Target ${formatDay(it)}", modifier = Modifier.padding(top = 9.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeadlinesScreen(
    deadlines: List<DeadlineEntity>,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (DeadlineEntity) -> Unit,
    onComplete: (DeadlineEntity) -> Unit,
    onDelete: ((DeadlineEntity) -> Unit)? = null
) {
    val today = rememberDaymarkNow().toLocalDate().toEpochDay()
    val active = remember(deadlines) {
        deadlines.filter { it.status != "COMPLETED" && !it.archived }.sortedBy { it.dueEpochDay }
    }
    val overdue = remember(active, today) { active.filter { it.dueEpochDay < today } }
    val upcoming = remember(active, today) { active.filter { it.dueEpochDay >= today } }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Deadlines", "Dates that deserve a little room", onBack = onBack)
        if (active.isEmpty()) {
            EmptyState("Nothing pressing right now.", "Add an assignment, application, payment or personal commitment when a date matters.", modifier = Modifier.weight(1f), actionLabel = "Add a deadline", onAction = onAdd, symbol = "⚑")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 6.dp, 18.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { SectionHeading("Open deadlines", "Add deadline", onAdd) }
                if (overdue.isNotEmpty()) {
                    item { Text("OVERDUE · ${overdue.size}", modifier = Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, letterSpacing = .8f.sp) }
                    items(overdue, key = { it.id }) { deadline -> DeadlineCard(deadline, true, onOpen, onComplete, modifier = Modifier.animateItem(), onDelete = onDelete?.let { { it(deadline) } }) }
                }
                if (upcoming.isNotEmpty()) {
                    item { Text("UPCOMING · ${upcoming.size}", modifier = Modifier.padding(top = 7.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = .8f.sp) }
                    items(upcoming, key = { it.id }) { deadline -> DeadlineCard(deadline, false, onOpen, onComplete, modifier = Modifier.animateItem(), onDelete = onDelete?.let { { it(deadline) } }) }
                }
            }
        }
    }
}

@Composable
private fun DeadlineCard(
    deadline: DeadlineEntity,
    overdue: Boolean,
    onOpen: (DeadlineEntity) -> Unit,
    onComplete: (DeadlineEntity) -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null
) {
    SoftCard(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), onClick = { onOpen(deadline) }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(if (overdue) MaterialTheme.colorScheme.error.copy(alpha = .1f) else MaterialTheme.colorScheme.primary.copy(alpha = .1f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Flag, contentDescription = null, tint = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.size(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(deadline.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (deadline.category.isBlank()) "Deadline" else deadline.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TinyPill(if (overdue) "${remainingLabel(deadline.dueEpochDay)}" else formatDay(deadline.dueEpochDay), tint = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                if (onDelete != null) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete deadline", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(deadline.description.ifBlank { "Due ${formatDay(deadline.dueEpochDay)}" }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Mark complete", modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onComplete(deadline) }.padding(horizontal = 9.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private data class InsightsData(
    val weekCompletions: List<TaskCompletionEntity>,
    val completionRate: Int,
    val daily: List<Pair<LocalDate, Int>>,
    val maxValue: Int,
    val mostProductive: LocalDate?,
    val overdue: Int,
    val avgDelay: Double
)

@Composable
fun InsightsScreen(
    tasks: List<TaskEntity>,
    completions: List<TaskCompletionEntity>,
    goals: List<GoalEntity>,
    activities: List<GoalActivityEntity>,
    onBack: () -> Unit
) {
    val today = rememberDaymarkNow().toLocalDate()
    val start = today.minusDays(6)
    val insights = remember(tasks, completions, goals, activities, today) {
        val weekly = CompletionInsights.lastSevenDays(completions, today, ZoneId.systemDefault())
        val wc = weekly.completions
        val wt = tasks.filter { task ->
            task.dueEpochDay?.let { LocalDate.ofEpochDay(it) in start..today } == true
        }
        val planned = (wt.map { it.id } + wc.map { it.taskId }).toSet().size
        val completedCount = wc.map { it.taskId }.toSet().size
        val cr = if (planned == 0) 0 else (completedCount * 100 / planned).coerceAtMost(100)
        val d = weekly.dailyCounts
        val mv = (d.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
        val mp = d.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
        val od = tasks.count { it.status != "COMPLETED" && !it.archived && it.dueEpochDay?.let { day -> day < today.toEpochDay() } == true }
        val ad = tasks.mapNotNull { task ->
            val completedAt = task.completedAtMillis ?: return@mapNotNull null
            val dueDay = task.dueEpochDay ?: return@mapNotNull null
            java.time.temporal.ChronoUnit.DAYS.between(LocalDate.ofEpochDay(dueDay), Instant.ofEpochMilli(completedAt).atZone(ZoneId.systemDefault()).toLocalDate()).coerceAtLeast(0)
        }.average()
        InsightsData(wc, cr, d, mv, mp, od, ad)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Insights", "Patterns, not judgment", onBack = onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 7.dp, 18.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("${insights.weekCompletions.size}", "completed · 7 days", Modifier.weight(1f))
                    StatCard("${insights.completionRate}%", "completion rate", Modifier.weight(1f))
                }
            }
            item {
                SoftCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(17.dp)) {
                        Text("COMPLETIONS THIS WEEK", style = MaterialTheme.typography.labelSmall, letterSpacing = .8f.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(17.dp))
                        Row(Modifier.fillMaxWidth().height(116.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                            insights.daily.forEach { (date, count) ->
                                val barHeight by animateDpAsState(
                                    targetValue = (18 + 63f * count / insights.maxValue).dp,
                                    animationSpec = Motion.standardTween(420),
                                    label = "InsightsBarHeight"
                                )
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom, modifier = Modifier.weight(1f)) {
                                    Text(if (count == 0) "" else count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(5.dp))
                                    Box(
                                        Modifier.width(18.dp).height(barHeight).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (date == insights.mostProductive) .95f else .48f))
                                    )
                                    Spacer(Modifier.height(7.dp))
                                    Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("${insights.overdue}", "currently overdue", Modifier.weight(1f))
                    StatCard(insights.avgDelay.takeIf { !it.isNaN() }?.let { "${"%.1f".format(Locale.getDefault(), it)} d" } ?: "—", "avg. delay", Modifier.weight(1f))
                }
            }
            item {
                SoftCard(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(17.dp)) {
                        Text("Goal activity", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        if (goals.isEmpty()) {
                            Text("Create a goal and link meaningful tasks to see active-day patterns here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            goals.take(3).forEach { goal ->
                                val days = activities.filter { it.goalId == goal.id }.map { it.activityEpochDay }.toSet()
                                val recentDays = days.count { it >= today.minusDays(6).toEpochDay() && it <= today.toEpochDay() }
                                Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(goal.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    TinyPill("$recentDays active days")
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text("Statistics use locally stored completion history. No activity is sent anywhere.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    SoftCard(modifier = modifier, shape = RoundedCornerShape(21.dp)) {
        Column(Modifier.padding(15.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(5.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun goalStreak(days: Set<Long>, today: Long): Int {
    var cursor = if (today in days) today else today - 1
    var streak = 0
    while (cursor in days) { streak++; cursor-- }
    return streak
}
