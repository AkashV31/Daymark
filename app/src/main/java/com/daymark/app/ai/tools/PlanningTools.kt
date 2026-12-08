package com.daymark.app.ai.tools

import com.daymark.app.data.CourseEntity
import com.daymark.app.data.CourseModuleEntity
import com.daymark.app.data.GoalEntity
import com.daymark.app.data.MilestoneEntity
import com.daymark.app.data.ProjectEntity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val GOAL_STATUSES = listOf("ACTIVE", "COMPLETED", "ARCHIVED")
private val GOAL_REF = listOf(
    ToolParameter("goalId", "string", "Goal ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the goal title (when no ID).")
)
private val PROJECT_REF = listOf(
    ToolParameter("projectId", "string", "Project ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the project title (when no ID).")
)
private val COURSE_REF = listOf(
    ToolParameter("courseId", "string", "Course ID from an earlier result."),
    ToolParameter("titleQuery", "string", "Words from the course title (when no ID).")
)

internal fun planningTools(ctx: ToolContext): List<DaymarkToolDefinition> = listOf(
    // Goals
    DaymarkToolDefinition(
        name = "list_goals",
        description = "List goals with progress.",
        parameters = listOf(ToolParameter("status", "string", "Default ACTIVE.", enumValues = GOAL_STATUSES + "ALL"))
    ) { args -> listGoals(ctx, args) },
    DaymarkToolDefinition(
        name = "add_goal",
        description = "Create a long-term goal.",
        parameters = listOf(
            ToolParameter("title", "string", "Goal title.", required = true),
            ToolParameter("description", "string", "Why it matters / details."),
            ToolParameter("startDate", "string", "YYYY-MM-DD. Default today."),
            ToolParameter("targetDate", "string", "Target date YYYY-MM-DD."),
            ToolParameter("progress", "integer", "Starting progress 0-100.")
        )
    ) { args -> addGoal(ctx, args) },
    DaymarkToolDefinition(
        name = "update_goal",
        description = "Edit a goal: progress, title, target date, or status.",
        parameters = GOAL_REF + listOf(
            ToolParameter("progress", "integer", "Progress 0-100."),
            ToolParameter("title", "string", "New title."),
            ToolParameter("description", "string", "New details."),
            ToolParameter("targetDate", "string", "Target date YYYY-MM-DD."),
            ToolParameter("status", "string", "Goal status.", enumValues = GOAL_STATUSES)
        )
    ) { args -> updateGoal(ctx, args) },
    DaymarkToolDefinition(
        name = "update_goal_progress",
        description = "Set a goal's progress percentage (same as update_goal with progress).",
        parameters = GOAL_REF + ToolParameter("progress", "integer", "Progress 0-100.", required = true)
    ) { args -> updateGoal(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_goal",
        description = "Delete a goal (needs the user's confirmation; can be undone).",
        parameters = GOAL_REF
    ) { args -> deleteGoal(ctx, args) },
    // Projects
    DaymarkToolDefinition(
        name = "list_projects",
        description = "List projects with milestone progress and open task counts.",
        parameters = listOf(ToolParameter("includeArchived", "boolean", "Also list archived projects."))
    ) { args -> listProjects(ctx, args) },
    DaymarkToolDefinition(
        name = "add_project",
        description = "Create a project, optionally with milestones and a parent goal.",
        parameters = listOf(
            ToolParameter("title", "string", "Project title.", required = true),
            ToolParameter("description", "string", "Details."),
            ToolParameter("targetDate", "string", "Target date YYYY-MM-DD."),
            ToolParameter("goal", "string", "Goal name or ID this project serves."),
            ToolParameter("milestones", "array", "Milestone titles in order.")
        )
    ) { args -> addProject(ctx, args) },
    DaymarkToolDefinition(
        name = "update_project",
        description = "Edit a project, add milestones, or tick a milestone done.",
        parameters = PROJECT_REF + listOf(
            ToolParameter("title", "string", "New title."),
            ToolParameter("description", "string", "New details."),
            ToolParameter("targetDate", "string", "Target date YYYY-MM-DD."),
            ToolParameter("status", "string", "Project status.", enumValues = GOAL_STATUSES),
            ToolParameter("goal", "string", "Goal name or ID (\"\" to unlink)."),
            ToolParameter("addMilestones", "array", "New milestone titles to append."),
            ToolParameter("completeMilestone", "string", "Words from a milestone to mark done."),
            ToolParameter("reopenMilestone", "string", "Words from a milestone to mark not done.")
        )
    ) { args -> updateProject(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_project",
        description = "Delete a project and its milestones (needs the user's confirmation; can be undone). Its tasks are kept.",
        parameters = PROJECT_REF
    ) { args -> deleteProject(ctx, args) },
    // Courses
    DaymarkToolDefinition(
        name = "list_courses",
        description = "List courses with progress and module completion.",
        parameters = emptyList()
    ) { listCourses(ctx) },
    DaymarkToolDefinition(
        name = "add_course",
        description = "Create a course, optionally with modules.",
        parameters = listOf(
            ToolParameter("title", "string", "Course title.", required = true),
            ToolParameter("platform", "string", "Where it's taught (school, Coursera...)."),
            ToolParameter("instructor", "string", "Instructor."),
            ToolParameter("category", "string", "Category label."),
            ToolParameter("startDate", "string", "YYYY-MM-DD."),
            ToolParameter("targetDate", "string", "Finish-by date YYYY-MM-DD."),
            ToolParameter("modules", "array", "Module titles in order.")
        )
    ) { args -> addCourse(ctx, args) },
    DaymarkToolDefinition(
        name = "update_course",
        description = "Edit a course, set progress, add modules, or tick a module done.",
        parameters = COURSE_REF + listOf(
            ToolParameter("title", "string", "New title."),
            ToolParameter("progress", "integer", "Progress 0-100."),
            ToolParameter("platform", "string", "Platform."),
            ToolParameter("instructor", "string", "Instructor."),
            ToolParameter("targetDate", "string", "Finish-by date YYYY-MM-DD."),
            ToolParameter("notes", "string", "Course notes (replaces)."),
            ToolParameter("addModules", "array", "New module titles to append."),
            ToolParameter("completeModule", "string", "Words from a module to mark done."),
            ToolParameter("reopenModule", "string", "Words from a module to mark not done.")
        )
    ) { args -> updateCourse(ctx, args) },
    DaymarkToolDefinition(
        name = "delete_course",
        description = "Delete a course and its modules (needs the user's confirmation; can be undone). Its tasks are kept.",
        parameters = COURSE_REF
    ) { args -> deleteCourse(ctx, args) }
)

// ---- Goals ---------------------------------------------------------------------------------

private suspend fun listGoals(ctx: ToolContext, args: ToolArgs): ToolResult {
    val status = args.enum("status", GOAL_STATUSES + "ALL") ?: "ACTIVE"
    val goals = ctx.io { ctx.database.goalDao().getAll() }
        .filter { status == "ALL" || it.status == status }
        .sortedWith(compareBy<GoalEntity>({ it.targetEpochDay ?: Long.MAX_VALUE }, { it.title }))
    return ToolResult.success(mapOf("goals" to ctx.jsonList(goals.take(ToolContext.MAX_LIST_LIMIT)) { ctx.goalJson(it) }))
}

private suspend fun addGoal(ctx: ToolContext, args: ToolArgs): ToolResult {
    val start = args.date("startDate") ?: ctx.today()
    val target = args.date("targetDate")
    if (target != null && target.isBefore(start)) invalidArgument("targetDate", "must be on or after the start date.")
    val goal = GoalEntity(
        title = args.requireText("title"),
        description = args.text("description").orEmpty(),
        startEpochDay = start.toEpochDay(),
        targetEpochDay = target?.toEpochDay(),
        progress = args.int("progress", 0..100) ?: 0
    )
    ctx.io { ctx.repository.saveGoal(goal) }
    return ToolResult.success(mapOf("goal" to ctx.goalJson(goal)))
}

private suspend fun updateGoal(ctx: ToolContext, args: ToolArgs): ToolResult {
    val goal = ctx.resolveGoal(args)
    val progress = args.int("progress", 0..100)
    val status = args.enum("status", GOAL_STATUSES)
    val updated = goal.copy(
        title = args.text("title") ?: goal.title,
        description = args.string("description") ?: goal.description,
        targetEpochDay = args.date("targetDate")?.toEpochDay() ?: goal.targetEpochDay,
        progress = progress ?: if (status == "COMPLETED") 100 else goal.progress,
        status = status ?: if (progress == 100) "COMPLETED" else goal.status
    )
    ctx.io { ctx.repository.saveGoal(updated) }
    return ToolResult.success(
        mapOf(
            "goalId" to JsonPrimitive(updated.id),
            "title" to JsonPrimitive(updated.title),
            "progress" to JsonPrimitive(updated.progress),
            "goal" to ctx.goalJson(updated)
        )
    )
}

private suspend fun deleteGoal(ctx: ToolContext, args: ToolArgs): ToolResult {
    val goal = ctx.resolveGoal(args)
    return ctx.requireConfirmation("Delete goal \"${goal.title}\" (${goal.progress}% done). Linked tasks are kept but unlinked.") {
        val snapshot = ctx.io { ctx.repository.deleteGoal(goal.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That goal no longer exists.")
        ctx.actions.pushUndo("Restore goal \"${goal.title}\"") { ctx.io { ctx.repository.restoreGoal(snapshot) } }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(goal.title), "undoAvailable" to JsonPrimitive(true)))
    }
}

// ---- Projects ------------------------------------------------------------------------------

private suspend fun listProjects(ctx: ToolContext, args: ToolArgs): ToolResult {
    val includeArchived = args.bool("includeArchived") == true
    val rows = ctx.io {
        val tasks = ctx.database.taskDao().getAll().filter { it.isOpen() }
        ctx.database.projectDao().getAll()
            .filter { includeArchived || it.status != ToolContext.STATUS_ARCHIVED }
            .map { project ->
                val milestones = ctx.repository.getMilestonesForProject(project.id)
                JsonObject(
                    ctx.projectJson(project) + mapOf(
                        "milestonesDone" to JsonPrimitive(milestones.count { it.isCompleted }),
                        "milestonesTotal" to JsonPrimitive(milestones.size),
                        "openTasks" to JsonPrimitive(tasks.count { it.projectId == project.id })
                    )
                )
            }
    }
    return ToolResult.success(mapOf("projects" to JsonArray(rows.take(ToolContext.MAX_LIST_LIMIT))))
}

private suspend fun addProject(ctx: ToolContext, args: ToolArgs): ToolResult {
    val project = ProjectEntity(
        title = args.requireText("title"),
        description = args.text("description").orEmpty(),
        targetEpochDay = args.date("targetDate")?.toEpochDay(),
        goalId = ctx.resolveLink(args, "goal").applyTo(null)
    )
    val milestones = args.stringList("milestones").orEmpty().mapIndexed { index, title ->
        MilestoneEntity(title = title, projectId = project.id, sortOrder = index)
    }
    ctx.io { ctx.repository.saveProjectWithMilestones(project, milestones) }
    return ToolResult.success(
        mapOf("project" to ctx.projectJson(project), "milestoneCount" to JsonPrimitive(milestones.size))
    )
}

private suspend fun updateProject(ctx: ToolContext, args: ToolArgs): ToolResult {
    val project = ctx.resolveProject(args)
    val existing = ctx.io { ctx.repository.getMilestonesForProject(project.id) }.sortedBy { it.sortOrder }
    val now = System.currentTimeMillis()
    var milestones = toggleChecklist(
        items = existing, args = args, completeKey = "completeMilestone", reopenKey = "reopenMilestone",
        label = "milestone", titleOf = MilestoneEntity::title, idOf = MilestoneEntity::id,
        isDone = MilestoneEntity::isCompleted
    ) { item, done -> item.copy(isCompleted = done, completedAtMillis = if (done) now else null) }
    milestones = milestones + args.stringList("addMilestones").orEmpty().map { title ->
        MilestoneEntity(title = title, projectId = project.id)
    }
    val updated = project.copy(
        title = args.text("title") ?: project.title,
        description = args.string("description") ?: project.description,
        targetEpochDay = args.date("targetDate")?.toEpochDay() ?: project.targetEpochDay,
        status = args.enum("status", GOAL_STATUSES) ?: project.status,
        goalId = ctx.resolveLink(args, "goal").applyTo(project.goalId)
    )
    ctx.io {
        ctx.repository.saveProjectWithMilestones(updated, milestones.mapIndexed { index, item -> item.copy(sortOrder = index) })
    }
    return ToolResult.success(
        mapOf(
            "project" to ctx.projectJson(updated),
            "milestones" to checklistJson(milestones, MilestoneEntity::title, MilestoneEntity::isCompleted)
        )
    )
}

private suspend fun deleteProject(ctx: ToolContext, args: ToolArgs): ToolResult {
    val project = ctx.resolveProject(args)
    return ctx.requireConfirmation("Delete project \"${project.title}\" and its milestones. Its tasks are kept.") {
        val snapshot = ctx.io { ctx.repository.deleteProject(project.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That project no longer exists.")
        ctx.actions.pushUndo("Restore project \"${project.title}\"") { ctx.io { ctx.repository.restoreProject(snapshot) } }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(project.title), "undoAvailable" to JsonPrimitive(true)))
    }
}

// ---- Courses -------------------------------------------------------------------------------

private suspend fun listCourses(ctx: ToolContext): ToolResult {
    val rows = ctx.io {
        ctx.database.courseDao().getAll().sortedBy { it.title }.map { course ->
            val modules = ctx.repository.getCourseModules(course.id)
            JsonObject(
                ctx.courseJson(course) + mapOf(
                    "modulesDone" to JsonPrimitive(modules.count { it.isCompleted }),
                    "modulesTotal" to JsonPrimitive(modules.size)
                )
            )
        }
    }
    return ToolResult.success(mapOf("courses" to JsonArray(rows.take(ToolContext.MAX_LIST_LIMIT))))
}

private suspend fun addCourse(ctx: ToolContext, args: ToolArgs): ToolResult {
    val course = CourseEntity(
        title = args.requireText("title"),
        platform = args.text("platform").orEmpty(),
        instructor = args.text("instructor").orEmpty(),
        category = args.text("category").orEmpty(),
        startEpochDay = args.date("startDate")?.toEpochDay(),
        targetEpochDay = args.date("targetDate")?.toEpochDay()
    )
    val modules = args.stringList("modules").orEmpty().mapIndexed { index, title ->
        CourseModuleEntity(courseId = course.id, title = title, sortOrder = index)
    }
    ctx.io { ctx.repository.saveCourseWithModules(course, modules) }
    return ToolResult.success(mapOf("course" to ctx.courseJson(course), "moduleCount" to JsonPrimitive(modules.size)))
}

private suspend fun updateCourse(ctx: ToolContext, args: ToolArgs): ToolResult {
    val course = ctx.resolveCourse(args)
    val existing = ctx.io { ctx.repository.getCourseModules(course.id) }.sortedBy { it.sortOrder }
    val now = System.currentTimeMillis()
    var modules = toggleChecklist(
        items = existing, args = args, completeKey = "completeModule", reopenKey = "reopenModule",
        label = "module", titleOf = CourseModuleEntity::title, idOf = CourseModuleEntity::id,
        isDone = CourseModuleEntity::isCompleted
    ) { item, done -> item.copy(isCompleted = done, completedAtMillis = if (done) now else null) }
    modules = modules + args.stringList("addModules").orEmpty().map { CourseModuleEntity(courseId = course.id, title = it) }
    val explicitProgress = args.int("progress", 0..100)
    val moduleProgress = if (modules.isNotEmpty() && modules != existing) modules.count { it.isCompleted } * 100 / modules.size else null
    val updated = course.copy(
        title = args.text("title") ?: course.title,
        platform = args.string("platform")?.trim() ?: course.platform,
        instructor = args.string("instructor")?.trim() ?: course.instructor,
        targetEpochDay = args.date("targetDate")?.toEpochDay() ?: course.targetEpochDay,
        notes = args.string("notes") ?: course.notes,
        progress = explicitProgress ?: moduleProgress ?: course.progress
    )
    ctx.io {
        ctx.repository.saveCourseWithModules(updated, modules.mapIndexed { index, item -> item.copy(sortOrder = index) })
    }
    return ToolResult.success(
        mapOf(
            "course" to ctx.courseJson(updated),
            "modules" to checklistJson(modules, CourseModuleEntity::title, CourseModuleEntity::isCompleted)
        )
    )
}

private suspend fun deleteCourse(ctx: ToolContext, args: ToolArgs): ToolResult {
    val course = ctx.resolveCourse(args)
    return ctx.requireConfirmation("Delete course \"${course.title}\" and its modules. Its tasks are kept.") {
        val snapshot = ctx.io { ctx.repository.deleteCourse(course.id) }
            ?: return@requireConfirmation ToolResult.failure("NOT_FOUND", "That course no longer exists.")
        ctx.actions.pushUndo("Restore course \"${course.title}\"") { ctx.io { ctx.repository.restoreCourse(snapshot) } }
        ToolResult.success(mapOf("deleted" to JsonPrimitive(course.title), "undoAvailable" to JsonPrimitive(true)))
    }
}

// ---- Shared checklist helpers ----------------------------------------------------------------

private fun <T> toggleChecklist(
    items: List<T>,
    args: ToolArgs,
    completeKey: String,
    reopenKey: String,
    label: String,
    titleOf: (T) -> String,
    idOf: (T) -> String,
    isDone: (T) -> Boolean,
    setDone: (T, Boolean) -> T
): List<T> {
    var result = items
    listOf(completeKey to true, reopenKey to false).forEach { (key, done) ->
        val ref = args.text(key) ?: return@forEach
        val target = when (val resolution = resolveByIdOrTitle(result, ref, null, idOf, titleOf)) {
            is Resolution.Found -> resolution.item
            is Resolution.Ambiguous -> throw ToolFailure(
                ToolResult.failure(
                    "AMBIGUOUS",
                    "More than one $label matched \"$ref\"; nothing was changed.",
                    mapOf("candidates" to JsonArray(resolution.candidates.map { JsonPrimitive(titleOf(it)) }))
                )
            )
            Resolution.NotFound -> throw ToolFailure(
                ToolResult.failure(
                    "NOT_FOUND",
                    "No $label matched \"$ref\".",
                    mapOf("available" to JsonArray(result.map { JsonPrimitive(titleOf(it)) }))
                )
            )
        }
        if (isDone(target) != done) result = result.map { if (idOf(it) == idOf(target)) setDone(it, done) else it }
    }
    return result
}

private fun <T> checklistJson(items: List<T>, titleOf: (T) -> String, isDone: (T) -> Boolean): JsonArray = buildJsonArray {
    items.forEach { item ->
        add(buildJsonObject {
            put("title", titleOf(item))
            put("done", isDone(item))
        })
    }
}
