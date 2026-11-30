package com.daymark.app.domain.focus

enum class PomodoroPhase(val label: String, val isBreak: Boolean) {
    FOCUS("Focus", false),
    SHORT_BREAK("Short break", true),
    LONG_BREAK("Long break", true)
}

data class PomodoroTransition(
    val phase: PomodoroPhase,
    val remainingSeconds: Int,
    val completedFocusRounds: Int
)

object PomodoroRules {
    const val DEFAULT_FOCUS_MINUTES = 25
    const val MIN_FOCUS_MINUTES = 5
    const val MAX_FOCUS_MINUTES = 120
    const val FOCUS_STEP_MINUTES = 5
    const val SHORT_BREAK_MINUTES = 5
    const val LONG_BREAK_MINUTES = 15
    const val ROUNDS_PER_LONG_BREAK = 4

    fun transitionAfterInterval(
        phase: PomodoroPhase,
        completedFocusRounds: Int,
        focusMinutes: Int
    ): PomodoroTransition {
        if (!phase.isBreak) {
            val rounds = completedFocusRounds + 1
            val longBreak = rounds % ROUNDS_PER_LONG_BREAK == 0
            return PomodoroTransition(
                phase = if (longBreak) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK,
                remainingSeconds = (if (longBreak) LONG_BREAK_MINUTES else SHORT_BREAK_MINUTES) * 60,
                completedFocusRounds = rounds
            )
        }
        return PomodoroTransition(PomodoroPhase.FOCUS, focusMinutes * 60, completedFocusRounds)
    }

    fun normalizeFocusMinutes(minutes: Int): Int {
        val bounded = minutes.coerceIn(MIN_FOCUS_MINUTES, MAX_FOCUS_MINUTES)
        return ((bounded + FOCUS_STEP_MINUTES / 2) / FOCUS_STEP_MINUTES) * FOCUS_STEP_MINUTES
    }
}
