package com.daymark.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daymark.app.data.DashboardWidgets
import com.daymark.app.data.AiIntegrationConfigStore
import com.daymark.app.data.AppearancePreferencesStore
import com.daymark.app.data.DeadlineEntity
import com.daymark.app.data.EventEntity
import com.daymark.app.data.GoalEntity
import com.daymark.app.data.NoteEntity
import com.daymark.app.data.ProjectEntity
import com.daymark.app.data.SearchResult
import com.daymark.app.data.TaskEntity
import com.daymark.app.data.UserPreferencesEntity
import com.daymark.app.data.CourseEntity
import com.daymark.app.data.RecurringDeleteScope
import com.daymark.app.ui.MoreDestination
import com.daymark.app.ui.screens.CoursesScreen
import com.daymark.app.ui.screens.DeadlinesScreen
import com.daymark.app.ui.screens.GoalsScreen
import com.daymark.app.ui.screens.HomeScreen
import com.daymark.app.ui.screens.FocusScreen
import com.daymark.app.ui.screens.InsightsScreen
import com.daymark.app.ui.screens.MoreHubScreen
import com.daymark.app.ui.screens.NotesScreen
import com.daymark.app.ui.screens.ProjectsScreen
import com.daymark.app.ui.screens.ScheduleScreen
import com.daymark.app.ui.screens.SettingsScreen
import com.daymark.app.ui.screens.TasksScreen
import com.daymark.app.ui.sheets.AddActionSheet
import com.daymark.app.ui.sheets.AiCommandSheet
import com.daymark.app.ui.sheets.CreateKind
import com.daymark.app.ui.sheets.CourseEditorSheet
import com.daymark.app.ui.sheets.DeadlineEditorSheet
import com.daymark.app.ui.sheets.EventEditorSheet
import com.daymark.app.ui.sheets.GoalEditorSheet
import com.daymark.app.ui.sheets.NoteEditorSheet
import com.daymark.app.ui.sheets.ProjectEditorSheet
import com.daymark.app.ui.sheets.QuickCaptureSheet
import com.daymark.app.ui.sheets.SearchSheet
import com.daymark.app.ui.sheets.TaskEditorSheet
import com.daymark.app.ui.theme.DaymarkTheme
import com.daymark.app.ui.theme.LocalDaymarkDesign
import com.daymark.app.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow

private enum class MainTab(val label: String) { HOME("Home"), SCHEDULE("Schedule"), TASKS("Tasks"), NOTES("Notes"), MORE("More") }

private sealed class DeleteConfirmation {
    data class Goal(val goal: GoalEntity) : DeleteConfirmation()
    data class Project(val project: ProjectEntity) : DeleteConfirmation()
    data class Course(val course: CourseEntity) : DeleteConfirmation()
}

@Composable
fun DaymarkApp(
    viewModel: DaymarkViewModel,
    notificationTarget: MutableStateFlow<Pair<String, String>?>,
    launchAction: MutableStateFlow<String?> = MutableStateFlow(null)
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val deadlines by viewModel.deadlines.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val completions by viewModel.completions.collectAsStateWithLifecycle()
    val goalActivities by viewModel.goalActivities.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val dashboard by viewModel.dashboard.collectAsStateWithLifecycle()
    val sounds by viewModel.sounds.collectAsStateWithLifecycle()
    val recurrenceRules by viewModel.recurrenceRules.collectAsStateWithLifecycle()
    val target by notificationTarget.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val aiIntegrationConfig by AiIntegrationConfigStore.observe(context).collectAsState()
    val appearancePreferences by AppearancePreferencesStore.observe(context).collectAsState()
    val focusMusicPrefs = remember(context) { context.getSharedPreferences("daymark_focus_music", android.content.Context.MODE_PRIVATE) }
    var focusMusicUriText by remember { mutableStateOf(focusMusicPrefs.getString("uri", null)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTabName by rememberSaveable { mutableStateOf(MainTab.HOME.name) }
    var moreBackStack by rememberSaveable { mutableStateOf(listOf(MoreDestination.HUB.name)) }
    val moreDestinationName = moreBackStack.lastOrNull() ?: MoreDestination.HUB.name
    val moreDestination = MoreDestination.entries.firstOrNull { it.name == moreDestinationName } ?: MoreDestination.HUB
    val localLlmEnabled = aiIntegrationConfig.localLlmEnabled
    var aiSheetOpen by remember { mutableStateOf(false) }

    fun pushMore(dest: MoreDestination) {
        moreBackStack = moreBackStack + dest.name
    }
    fun popMore(): Boolean {
        return if (moreBackStack.size > 1) {
            moreBackStack = moreBackStack.dropLast(1)
            true
        } else false
    }

    val screenStateHolder = rememberSaveableStateHolder()
    val preferencesLoaded by viewModel.preferencesLoaded.collectAsStateWithLifecycle()
    // Tell Android 12+ which night mode Daymark uses so the launch splash matches the app's
    // theme instead of the system's. Waits for the stored value so defaults never get written.
    LaunchedEffect(preferencesLoaded, preferences.themeKey) {
        if (preferencesLoaded) applyAppNightMode(context, preferences.themeKey)
    }
    var addSheetOpen by remember { mutableStateOf(false) }
    var searchSheetOpen by remember { mutableStateOf(false) }
    var editorKind by remember { mutableStateOf<CreateKind?>(null) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var editingEvent by remember { mutableStateOf<EventEntity?>(null) }
    var editingDeadline by remember { mutableStateOf<DeadlineEntity?>(null) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var editingGoal by remember { mutableStateOf<GoalEntity?>(null) }
    var editingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var editingCourse by remember { mutableStateOf<CourseEntity?>(null) }

    var deleteConfirmation by remember { mutableStateOf<DeleteConfirmation?>(null) }
    var recurringDeleteTarget by remember { mutableStateOf<TaskEntity?>(null) }

    fun requestDeleteTask(task: TaskEntity) {
        if (task.seriesId != null || task.recurrenceRuleId != null) {
            recurringDeleteTarget = task
        } else {
            viewModel.deleteTask(task.id)
        }
    }

    val selectedTab = MainTab.entries.firstOrNull { it.name == selectedTabName } ?: MainTab.HOME

    val closeEditor = {
        editorKind = null
        editingTask = null
        editingEvent = null
        editingDeadline = null
        editingNote = null
        editingGoal = null
        editingProject = null
        editingCourse = null
    }

    val canHandleBack = aiSheetOpen || addSheetOpen || searchSheetOpen || editorKind != null ||
        deleteConfirmation != null || recurringDeleteTarget != null ||
        (selectedTab == MainTab.MORE && moreBackStack.size > 1) ||
        selectedTab != MainTab.HOME

    BackHandler(enabled = canHandleBack) {
        when {
            aiSheetOpen -> aiSheetOpen = false
            addSheetOpen -> addSheetOpen = false
            searchSheetOpen -> searchSheetOpen = false
            editorKind != null -> closeEditor()
            deleteConfirmation != null -> deleteConfirmation = null
            recurringDeleteTarget != null -> recurringDeleteTarget = null
            selectedTab == MainTab.MORE && moreBackStack.size > 1 -> popMore()
            selectedTab != MainTab.HOME -> selectedTabName = MainTab.HOME.name
        }
    }

    var notificationEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var exactAlarmsAllowed by remember { mutableStateOf(exactAlarmPermission(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                exactAlarmsAllowed = exactAlarmPermission(context)
                viewModel.refreshReminders()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            if (message.actionLabel != null && message.action != null) {
                val result = snackbarHostState.showSnackbar(
                    message = message.text,
                    actionLabel = message.actionLabel,
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) {
                    message.action.invoke()
                }
            } else {
                snackbarHostState.showSnackbar(
                    message = message.text,
                    duration = SnackbarDuration.Short
                )
            }
        }
    }
    LaunchedEffect(target) {
        val request = target ?: return@LaunchedEffect
        selectedTabName = when (request.first) {
            "TASK" -> MainTab.TASKS.name
            "EVENT" -> MainTab.SCHEDULE.name
            "DEADLINE" -> MainTab.MORE.name.also {
                moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.DEADLINES.name)
            }
            else -> MainTab.HOME.name
        }
        try {
            when (request.first) {
                "TASK" -> viewModel.getTask(request.second)?.takeUnless { it.archived }?.let {
                    editingTask = it
                    editorKind = CreateKind.TASK
                }
                "EVENT" -> viewModel.getEvent(request.second)?.takeUnless { it.archived }?.let {
                    editingEvent = it
                    editorKind = CreateKind.EVENT
                }
                "DEADLINE" -> viewModel.getDeadline(request.second)?.takeUnless { it.archived }?.let {
                    editingDeadline = it
                    editorKind = CreateKind.DEADLINE
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            snackbarHostState.showSnackbar(
                error.message?.takeIf { it.isNotBlank() } ?: "Could not open this reminder."
            )
        } finally {
            notificationTarget.value = null
        }
    }

    val engagement by com.daymark.app.data.EngagementPreferencesStore.observe(context).collectAsState()
    val pendingLaunch by launchAction.collectAsStateWithLifecycle()
    LaunchedEffect(pendingLaunch) {
        when (pendingLaunch) {
            com.daymark.app.LaunchActions.QUICK_CAPTURE -> editorKind = CreateKind.QUICK_CAPTURE
            com.daymark.app.LaunchActions.NEW_TASK -> {
                editingTask = null
                editorKind = CreateKind.TASK
            }
            com.daymark.app.LaunchActions.FOCUS -> {
                selectedTabName = MainTab.MORE.name
                moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.FOCUS.name)
            }
            com.daymark.app.LaunchActions.TODAY -> selectedTabName = MainTab.HOME.name
            com.daymark.app.LaunchActions.TASKS -> selectedTabName = MainTab.TASKS.name
            else -> return@LaunchedEffect
        }
        launchAction.value = null
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationEnabled = granted || NotificationManagerCompat.from(context).areNotificationsEnabled()
        viewModel.refreshReminders()
    }
    /** Turns a daily brief on; asks for notification permission only if it's actually missing. */
    fun setBrief(morning: Boolean? = null, evening: Boolean? = null) {
        com.daymark.app.data.EngagementPreferencesStore.update(context) {
            it.copy(
                morningBriefEnabled = morning ?: it.morningBriefEnabled,
                eveningPlanEnabled = evening ?: it.eveningPlanEnabled,
                briefOfferAnswered = true
            )
        }
        com.daymark.app.notifications.DailyBriefScheduler.sync(context)
        val turningOn = morning == true || evening == true
        if (turningOn && !NotificationManagerCompat.from(context).areNotificationsEnabled() && Build.VERSION.SDK_INT >= 33) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.restoreBackup(uri)
    }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.importSound(uri)
    }
    val focusMusicLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            focusMusicPrefs.edit().putString("uri", uri.toString()).apply()
            focusMusicUriText = uri.toString()
        }
    }

    DaymarkTheme(
        themeKey = preferences.themeKey,
        accentKey = preferences.accentKey,
        designStyle = appearancePreferences.designStyle,
        fontChoice = appearancePreferences.fontChoice
    ) {
        val design = LocalDaymarkDesign.current
        val showAddFab = selectedTab != MainTab.MORE || moreDestination in setOf(
            MoreDestination.GOALS,
            MoreDestination.PROJECTS,
            MoreDestination.COURSES,
            MoreDestination.DEADLINES
        )
        val openAiSheet: (() -> Unit)? = if (localLlmEnabled) ({ aiSheetOpen = true }) else null
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = showAddFab,
                    enter = fadeIn(Motion.fastTween()) + scaleIn(initialScale = 0.88f, animationSpec = Motion.fastTween()),
                    exit = fadeOut(Motion.fastTween()) + scaleOut(targetScale = 0.88f, animationSpec = Motion.fastTween())
                ) {
                    FloatingActionButton(
                        onClick = { addSheetOpen = true },
                        modifier = Modifier.size(54.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(design.buttonCorner + 4.dp),
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = if (design.useHairlineBorders) 1.dp else 3.dp,
                            pressedElevation = 4.dp
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add", modifier = Modifier.size(24.dp))
                    }
                }
            },
            bottomBar = {
                Column {
                    if (design.useHairlineBorders) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
                    }
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = if (design.useHairlineBorders) 0.dp else 1.dp
                    ) {
                        MainTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    selectedTabName = tab.name
                                    if (tab == MainTab.MORE) moreBackStack = listOf(MoreDestination.HUB.name)
                                },
                                icon = {
                                    val icon = when (tab) {
                                        MainTab.HOME -> Icons.Rounded.Home
                                        MainTab.SCHEDULE -> Icons.Rounded.CalendarMonth
                                        MainTab.TASKS -> Icons.Rounded.Checklist
                                        MainTab.NOTES -> Icons.AutoMirrored.Rounded.Notes
                                        MainTab.MORE -> Icons.Rounded.MoreHoriz
                                    }
                                    Icon(icon, contentDescription = tab.label, modifier = Modifier.size(21.dp))
                                },
                                label = {
                                    Text(
                                        tab.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier.fillMaxSize().padding(padding),
                transitionSpec = {
                    // Plain crossfade: scaling the whole screen forced an offscreen layer per frame.
                    fadeIn(Motion.fastTween(170)) togetherWith fadeOut(Motion.fastTween(90))
                },
                label = "Daymark section"
            ) { tab ->
              // Keeps each tab's scroll position and local UI state (filters, selected view)
              // when switching away and back, instead of rebuilding it from scratch.
              screenStateHolder.SaveableStateProvider("tab:${tab.name}") {
                when (tab) {
                    MainTab.HOME -> HomeScreen(
                        tasks = tasks, events = events, deadlines = deadlines, goals = goals,
                        goalActivities = goalActivities, notes = notes, courses = courses,
                        dashboard = dashboard, preferences = preferences,
                        onSearch = { searchSheetOpen = true },
                        onAskAi = openAiSheet,
                        onOpenTasks = { selectedTabName = MainTab.TASKS.name },
                        onOpenSchedule = { selectedTabName = MainTab.SCHEDULE.name },
                        onOpenGoals = { selectedTabName = MainTab.MORE.name; moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.GOALS.name) },
                        onOpenCourses = { selectedTabName = MainTab.MORE.name; moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.COURSES.name) },
                        onOpenNotes = { selectedTabName = MainTab.NOTES.name },
                        onOpenFocus = { selectedTabName = MainTab.MORE.name; moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.FOCUS.name) },
                        onToggleTask = { task -> if (task.status == "COMPLETED") viewModel.uncompleteTask(task.id) else viewModel.completeTask(task.id) },
                        onOpenTask = { editingTask = it; editorKind = CreateKind.TASK },
                        onOpenEvent = { editingEvent = it; editorKind = CreateKind.EVENT },
                        onOpenDeadline = { selectedTabName = MainTab.MORE.name; moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.DEADLINES.name); editingDeadline = it; editorKind = CreateKind.DEADLINE },
                        onCreateTask = { editorKind = CreateKind.TASK },
                        onQuickCapture = { editorKind = CreateKind.QUICK_CAPTURE },
                        completions = completions,
                        engagement = engagement,
                        onEnableMorningBrief = { setBrief(morning = true) },
                        onDismissBriefOffer = {
                            com.daymark.app.data.EngagementPreferencesStore.update(context) { it.copy(briefOfferAnswered = true) }
                        },
                        onDismissRecap = { weekStart ->
                            com.daymark.app.data.EngagementPreferencesStore.update(context) { it.copy(recapDismissedWeek = weekStart) }
                        }
                    )
                    MainTab.SCHEDULE -> ScheduleScreen(
                        tasks = tasks, events = events, deadlines = deadlines, preferences = preferences,
                        recurrenceRules = recurrenceRules,
                        onSearch = { searchSheetOpen = true },
                        onAskAi = openAiSheet,
                        onOpenTask = { editingTask = it; editorKind = CreateKind.TASK },
                        onOpenEvent = { editingEvent = it; editorKind = CreateKind.EVENT },
                        onOpenDeadline = { selectedTabName = MainTab.MORE.name; moreBackStack = listOf(MoreDestination.HUB.name, MoreDestination.DEADLINES.name); editingDeadline = it; editorKind = CreateKind.DEADLINE }
                    )
                    MainTab.TASKS -> TasksScreen(
                        tasks = tasks, preferences = preferences,
                        onSearch = { searchSheetOpen = true },
                        onAskAi = openAiSheet,
                        onOpenTask = { editingTask = it; editorKind = CreateKind.TASK },
                        onToggleTask = { task -> if (task.status == "COMPLETED") viewModel.uncompleteTask(task.id) else viewModel.completeTask(task.id) },
                        onCreateTask = { editorKind = CreateKind.TASK },
                        onDeleteTask = { requestDeleteTask(it) }
                    )
                    MainTab.NOTES -> NotesScreen(
                        notes = notes,
                        onSearch = { searchSheetOpen = true },
                        onAskAi = openAiSheet,
                        onCreate = { editorKind = CreateKind.NOTE },
                        onOpen = { editingNote = it; editorKind = CreateKind.NOTE },
                        onDeleteNote = { viewModel.deleteNote(it.id) }
                    )
                    MainTab.MORE -> AnimatedContent(
                        targetState = moreDestination,
                        transitionSpec = {
                            val forward = targetState != MoreDestination.HUB
                            val enterOffset = if (forward) { width: Int -> width / 12 } else { width: Int -> -width / 12 }
                            val exitOffset = if (forward) { width: Int -> -width / 16 } else { width: Int -> width / 16 }
                            (slideInHorizontally(Motion.standardTween(190), enterOffset) + fadeIn(Motion.fastTween(150))) togetherWith
                                (slideOutHorizontally(Motion.fastTween(130), exitOffset) + fadeOut(Motion.fastTween(110)))
                        },
                        label = "More destination"
                    ) { currentMore ->
                      screenStateHolder.SaveableStateProvider("more:${currentMore.name}") {
                        when (currentMore) {
                            MoreDestination.HUB -> MoreHubScreen { pushMore(it) }
                            MoreDestination.GOALS -> GoalsScreen(
                                goals, goalActivities,
                                onBack = { popMore() },
                                onAdd = { editingGoal = null; editorKind = CreateKind.GOAL },
                                onOpen = { editingGoal = it; editorKind = CreateKind.GOAL },
                                onDelete = { deleteConfirmation = DeleteConfirmation.Goal(it) }
                            )
                            MoreDestination.PROJECTS -> ProjectsScreen(
                                projects,
                                onBack = { popMore() },
                                onAdd = { editingProject = null; editorKind = CreateKind.PROJECT },
                                onOpen = { editingProject = it; editorKind = CreateKind.PROJECT },
                                onDelete = { deleteConfirmation = DeleteConfirmation.Project(it) }
                            )
                            MoreDestination.COURSES -> CoursesScreen(
                                courses,
                                onBack = { popMore() },
                                onAdd = { editingCourse = null; editorKind = CreateKind.COURSE },
                                onOpen = { editingCourse = it; editorKind = CreateKind.COURSE },
                                onDelete = { deleteConfirmation = DeleteConfirmation.Course(it) }
                            )
                            MoreDestination.DEADLINES -> DeadlinesScreen(
                                deadlines,
                                onBack = { popMore() },
                                onAdd = { editingDeadline = null; editorKind = CreateKind.DEADLINE },
                                onOpen = { editingDeadline = it; editorKind = CreateKind.DEADLINE },
                                onComplete = { viewModel.completeDeadline(it.id) },
                                onDelete = { viewModel.deleteDeadline(it.id) }
                            )
                            MoreDestination.INSIGHTS -> InsightsScreen(tasks, completions, goals, goalActivities) { popMore() }
                            MoreDestination.FOCUS -> FocusScreen(
                                tasks = tasks,
                                musicUri = focusMusicUriText?.let(Uri::parse),
                                onBack = { popMore() },
                                onCompleteTask = { viewModel.completeTask(it) },
                                onChooseMusic = { focusMusicLauncher.launch(arrayOf("audio/*")) },
                                onUseAmbientMusic = { focusMusicPrefs.edit().remove("uri").apply(); focusMusicUriText = null }
                            )
                            MoreDestination.SETTINGS -> SettingsScreen(
                                preferences = preferences,
                                appearance = appearancePreferences,
                                dashboard = dashboard,
                                sounds = sounds,
                                notificationsEnabled = notificationEnabled,
                                exactAlarmsAllowed = exactAlarmsAllowed,
                                onBack = { popMore() },
                                onSaveName = { viewModel.savePreferences(preferences.copy(displayName = it)) },
                                onTheme = { viewModel.setTheme(it) },
                                onAccent = { viewModel.setAccent(it) },
                                onDesignStyle = { AppearancePreferencesStore.setDesignStyle(context, it) },
                                onFontChoice = { AppearancePreferencesStore.setFontChoice(context, it) },
                                onToggle24HourClock = { viewModel.setUse24HourClock(it) },
                                onToggleLoudReminders = { viewModel.setLoudReminders(it) },
                                onSound = { viewModel.selectSound(it) },
                                onTestSound = { viewModel.sendTestNotification() },
                                onImportSound = { audioLauncher.launch(arrayOf("audio/*")) },
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= 33) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    else openAppNotificationSettings(context)
                                },
                                onOpenNotificationSettings = { openAppNotificationSettings(context) },
                                onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
                                onDashboardChange = { viewModel.updateDashboard(it) },
                                onMoveWidget = { key, delta -> viewModel.moveDashboardWidget(key, delta) },
                                onExportBackup = { exportLauncher.launch("Daymark-backup-v1.json") },
                                onImportBackup = { importLauncher.launch(arrayOf("application/json", "text/json", "application/octet-stream")) },
                                onResetData = { viewModel.resetApplicationData() }
                            )
                        }
                      }
                    }
                }
              }
            }
        }

    // First launch only; skippable. Drawn above the app until answered.
    if (preferencesLoaded && !engagement.welcomeSeen) {
        com.daymark.app.ui.screens.WelcomeScreen(initialName = preferences.displayName) { name, morningBrief ->
            if (name.isNotBlank() && name != preferences.displayName) {
                viewModel.savePreferences(preferences.copy(displayName = name))
            }
            com.daymark.app.data.EngagementPreferencesStore.update(context) {
                it.copy(welcomeSeen = true, briefOfferAnswered = it.briefOfferAnswered || morningBrief)
            }
            if (morningBrief) setBrief(morning = true)
        }
    }

    if (addSheetOpen) {
        AddActionSheet(onDismiss = { addSheetOpen = false }) { kind ->
            addSheetOpen = false
            editingTask = null
            editingEvent = null
            editingDeadline = null
            editingNote = null
            editingGoal = null
            editingProject = null
            editingCourse = null
            editorKind = kind
        }
    }

    when (editorKind) {
        CreateKind.TASK, CreateKind.REMINDER, CreateKind.FITNESS -> TaskEditorSheet(
            existing = editingTask,
            forceReminder = editorKind == CreateKind.REMINDER,
            initialCategory = if (editorKind == CreateKind.FITNESS) "Fitness" else "",
            use24HourClock = preferences.use24HourClock,
            projects = projects, goals = goals, courses = courses,
            onLoadReminders = viewModel::reminderOffsets,
            onLoadRule = viewModel::recurrenceRule,
            onLoadSubtasks = viewModel::getSubtasks,
            onDismiss = closeEditor,
            onDelete = editingTask?.let { task -> { requestDeleteTask(task) } },
            onArchive = editingTask?.let { task -> { viewModel.archiveTask(task.id) } },
            onSave = { task, frequency, interval, mask, endDay, count, offsets, scope, subtasks ->
                viewModel.saveTaskWithSubtasks(task, frequency, interval, mask, endDay, count, offsets, scope, subtasks)
            }
        )
        CreateKind.QUICK_CAPTURE -> QuickCaptureSheet(
            use24HourClock = preferences.use24HourClock,
            onDismiss = closeEditor,
            onSaveTask = { task ->
                viewModel.saveTask(
                    task = task,
                    frequency = "NONE",
                    interval = 1,
                    weekdaysMask = 0,
                    endEpochDay = null,
                    occurrenceLimit = null,
                    reminderOffsets = emptySet(),
                    editScope = "THIS_OCCURRENCE"
                )
            }
        )
        CreateKind.EVENT -> EventEditorSheet(
            existing = editingEvent,
            use24HourClock = preferences.use24HourClock,
            onLoadReminders = viewModel::reminderOffsets,
            onDismiss = closeEditor,
            onDelete = editingEvent?.let { event -> { viewModel.deleteEvent(event.id) } },
            onSave = { event, reminders -> viewModel.saveEvent(event, reminders) }
        )
        CreateKind.DEADLINE -> DeadlineEditorSheet(
            existing = editingDeadline,
            use24HourClock = preferences.use24HourClock,
            onLoadReminders = viewModel::reminderOffsets,
            onDismiss = closeEditor,
            onDelete = editingDeadline?.let { deadline -> { viewModel.deleteDeadline(deadline.id) } },
            onSave = { deadline, reminders -> viewModel.saveDeadline(deadline, reminders) }
        )
        CreateKind.NOTE -> NoteEditorSheet(
            existing = editingNote,
            onDismiss = closeEditor,
            onDelete = editingNote?.let { note -> { viewModel.deleteNote(note.id) } },
            onSave = { viewModel.saveNote(it) }
        )
        CreateKind.GOAL -> GoalEditorSheet(
            existing = editingGoal,
            onDismiss = closeEditor,
            onDelete = editingGoal?.let { goal -> { deleteConfirmation = DeleteConfirmation.Goal(goal) } },
            onSave = { viewModel.saveGoal(it) }
        )
        CreateKind.PROJECT -> ProjectEditorSheet(
            existing = editingProject,
            goals = goals,
            onLoadMilestones = viewModel::getMilestonesForProject,
            onDismiss = closeEditor,
            onDelete = editingProject?.let { project -> { deleteConfirmation = DeleteConfirmation.Project(project) } },
            onSave = { project, milestones ->
                viewModel.saveProjectWithMilestones(project, milestones)
            }
        )
        CreateKind.COURSE -> CourseEditorSheet(
            existing = editingCourse,
            onLoadModules = viewModel::getCourseModules,
            onDismiss = closeEditor,
            onDelete = editingCourse?.let { course -> { deleteConfirmation = DeleteConfirmation.Course(course) } },
            onSave = { course, modules ->
                viewModel.saveCourseWithModules(course, modules)
            }
        )
        null -> Unit
    }

    deleteConfirmation?.let { conf ->
        val (title, text, confirmAction) = when (conf) {
            is DeleteConfirmation.Goal -> Triple(
                "Delete goal?",
                "Deleting \"${conf.goal.title}\" will also remove any milestones linked to this goal. This can be undone from the snackbar.",
                { viewModel.deleteGoal(conf.goal.id) }
            )
            is DeleteConfirmation.Project -> Triple(
                "Delete project?",
                "Deleting \"${conf.project.title}\" will also remove all milestones within this project. This can be undone from the snackbar.",
                { viewModel.deleteProject(conf.project.id) }
            )
            is DeleteConfirmation.Course -> Triple(
                "Delete course?",
                "Deleting \"${conf.course.title}\" will also remove all modules inside it. This can be undone from the snackbar.",
                { viewModel.deleteCourse(conf.course.id) }
            )
        }
        AlertDialog(
            onDismissRequest = { deleteConfirmation = null },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAction()
                        deleteConfirmation = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmation = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    recurringDeleteTarget?.let { task ->
        AlertDialog(
            onDismissRequest = { recurringDeleteTarget = null },
            title = { Text("Delete recurring task") },
            text = { Text("Choose which occurrences of \"${task.title}\" to delete:") },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.deleteRecurringTask(task.id, RecurringDeleteScope.THIS_OCCURRENCE)
                            recurringDeleteTarget = null
                        }
                    ) {
                        Text("Just this occurrence")
                    }
                    TextButton(
                        onClick = {
                            viewModel.deleteRecurringTask(task.id, RecurringDeleteScope.THIS_AND_FUTURE)
                            recurringDeleteTarget = null
                        }
                    ) {
                        Text("This and all future occurrences")
                    }
                    TextButton(
                        onClick = {
                            viewModel.deleteRecurringTask(task.id, RecurringDeleteScope.ENTIRE_SERIES)
                            recurringDeleteTarget = null
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("All occurrences (entire series)")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { recurringDeleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (searchSheetOpen) {
        SearchSheet(
            onDismiss = { searchSheetOpen = false },
            onSearch = viewModel::search,
            onOpenResult = { result ->
                searchSheetOpen = false
                routeSearchResult(result, tasks, events, deadlines, notes, goals, projects, courses) { tab, page, kind, record ->
                    selectedTabName = tab.name
                    moreBackStack = listOf(MoreDestination.HUB.name, page.name)
                    when (kind) {
                        CreateKind.TASK -> editingTask = record as? TaskEntity
                        CreateKind.EVENT -> editingEvent = record as? EventEntity
                        CreateKind.DEADLINE -> editingDeadline = record as? DeadlineEntity
                        CreateKind.NOTE -> editingNote = record as? NoteEntity
                        CreateKind.GOAL -> editingGoal = record as? GoalEntity
                        CreateKind.PROJECT -> editingProject = record as? ProjectEntity
                        CreateKind.COURSE -> editingCourse = record as? CourseEntity
                        else -> Unit
                    }
                    editorKind = kind.takeIf { record != null }
                }
            }
        )
    }
    if (aiSheetOpen && localLlmEnabled) {
        AiCommandSheet(
            config = AiIntegrationConfigStore.snapshot(context),
            onDismiss = { aiSheetOpen = false }
        )
    }
    }
}

private fun routeSearchResult(
    result: SearchResult,
    tasks: List<TaskEntity>,
    events: List<EventEntity>,
    deadlines: List<DeadlineEntity>,
    notes: List<NoteEntity>,
    goals: List<GoalEntity>,
    projects: List<ProjectEntity>,
    courses: List<CourseEntity>,
    open: (MainTab, MoreDestination, CreateKind, Any?) -> Unit
) {
    when (result.type) {
        "TASK" -> open(MainTab.TASKS, MoreDestination.HUB, CreateKind.TASK, tasks.firstOrNull { it.id == result.id })
        "EVENT" -> open(MainTab.SCHEDULE, MoreDestination.HUB, CreateKind.EVENT, events.firstOrNull { it.id == result.id })
        "DEADLINE" -> open(MainTab.MORE, MoreDestination.DEADLINES, CreateKind.DEADLINE, deadlines.firstOrNull { it.id == result.id })
        "NOTE" -> open(MainTab.NOTES, MoreDestination.HUB, CreateKind.NOTE, notes.firstOrNull { it.id == result.id })
        "GOAL" -> open(MainTab.MORE, MoreDestination.GOALS, CreateKind.GOAL, goals.firstOrNull { it.id == result.id })
        "PROJECT" -> open(MainTab.MORE, MoreDestination.PROJECTS, CreateKind.PROJECT, projects.firstOrNull { it.id == result.id })
        "COURSE" -> open(MainTab.MORE, MoreDestination.COURSES, CreateKind.COURSE, courses.firstOrNull { it.id == result.id })
    }
}

private fun exactAlarmPermission(context: android.content.Context): Boolean = runCatching {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (context.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
}.getOrDefault(false)

private fun openAppNotificationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openExactAlarmSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun applyAppNightMode(context: android.content.Context, themeKey: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val uiModeManager = context.getSystemService(android.app.UiModeManager::class.java) ?: return
    val mode = when (themeKey.uppercase()) {
        "DARK" -> android.app.UiModeManager.MODE_NIGHT_YES
        "LIGHT" -> android.app.UiModeManager.MODE_NIGHT_NO
        else -> android.app.UiModeManager.MODE_NIGHT_AUTO
    }
    // Re-applying the same value is a no-op, so no configuration change is triggered.
    uiModeManager.setApplicationNightMode(mode)
}
