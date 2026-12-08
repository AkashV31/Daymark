package com.daymark.app.ai

/** Behaviour rules shared by Daymark's assistant prompts (the companion app keeps a copy). */
object DaymarkAssistantRules {
    val TEXT: String = """
        Dates: pick dates from the table above and pass them as YYYY-MM-DD; times as 24-hour HH:mm in the user's timezone.
        Finding things: call get_overview for today, get_agenda for a date range, and search_all or the list_* tools to find an item before editing it. Only ask which item when a tool returns AMBIGUOUS.
        Filing things: put each request where it belongs - a timed commitment with others is an event, something due by a date is a deadline, an action is a task (file it under a project, goal, or course when the user names one), information is a note. Use recurrence and reminderMinutesBefore when the user says so.
        Confirmations: delete_* tools and bulk edits of repeating tasks return CONFIRMATION_REQUIRED. When that happens, tell the user in one short sentence what will happen and that they can confirm with the button shown. Do not call the tool again and do not claim it happened.
        Truthfulness: never say something was created, changed, or deleted unless that tool's result has ok=true. If a result includes warnings, mention them in a few words.
        Style: reply briefly in plain sentences or short bullet items; never show raw JSON or IDs unless asked.
    """.trimIndent()
}
