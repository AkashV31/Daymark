package com.daymark.app.domain

/** Builds the text of the optional morning brief and evening planning nudge. Pure and unit-tested. */
object DailyBriefComposer {
    data class Brief(val title: String, val body: String)

    fun morning(today: TodaySnapshot, greetingName: String = ""): Brief {
        val name = greetingName.trim().takeIf { it.isNotEmpty() }?.let { ", $it" }.orEmpty()
        val parts = buildList {
            if (today.openToday.isNotEmpty()) add(count(today.openToday.size, "task"))
            if (today.eventsToday.isNotEmpty()) add(count(today.eventsToday.size, "event"))
            if (today.overdue.isNotEmpty()) add("${today.overdue.size} overdue")
        }
        val title = if (parts.isEmpty()) "Good morning$name" else "Good morning$name · ${parts.joinToString(", ")}"
        val lines = buildList {
            today.openToday.take(3).forEach { add("• ${it.title}") }
            if (today.openToday.size > 3) add("…and ${today.openToday.size - 3} more")
            today.deadlinesSoon.firstOrNull()?.let { add("Deadline soon: ${it.title}") }
        }
        val body = if (lines.isEmpty()) {
            "Nothing planned yet. A calm slate: tap to plan your day."
        } else {
            lines.joinToString("\n")
        }
        return Brief(title, body)
    }

    /** [tomorrow] is the snapshot computed for tomorrow's date. */
    fun evening(today: TodaySnapshot, tomorrow: TodaySnapshot): Brief {
        val done = today.completedToday.size
        val title = when {
            today.dayComplete -> "Day complete · plan tomorrow?"
            done > 0 -> "${count(done, "task")} done today · plan tomorrow?"
            else -> "Plan tomorrow?"
        }
        val planned = tomorrow.openToday.size + tomorrow.eventsToday.size
        val body = if (planned == 0) {
            "Tomorrow is still open. Take a minute to decide what matters."
        } else {
            "Tomorrow so far: ${count(planned, "item")}. Tap to review or add more."
        }
        return Brief(title, body)
    }

    private fun count(n: Int, noun: String) = "$n $noun" + if (n == 1) "" else "s"
}
