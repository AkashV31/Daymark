package com.daymark.app.ui

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private data class FormatKey(val pattern: String, val locale: Locale)
private val formatters = ConcurrentHashMap<FormatKey, DateTimeFormatter>()

@Composable
fun rememberDaymarkNow(): LocalDateTime {
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            val current = LocalDateTime.now()
            value = current
            val millisIntoMinute = current.second * 1_000L + current.nano / 1_000_000L
            delay((60_000L - millisIntoMinute).coerceAtLeast(1L))
        }
    }
    return now
}

private fun formatter(pattern: String): DateTimeFormatter {
    val key = FormatKey(pattern, Locale.getDefault())
    return formatters.computeIfAbsent(key) { DateTimeFormatter.ofPattern(it.pattern, it.locale) }
}

fun formatDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(formatter("EEE, d MMM"))
fun formatLongDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(formatter("EEEE, d MMMM yyyy"))
fun formatMonth(date: LocalDate): String = date.format(formatter("MMMM yyyy"))
fun formatTime(minuteOfDay: Int?, use24Hour: Boolean = false): String {
    if (minuteOfDay == null) return "Any time"
    val time = LocalTime.of((minuteOfDay / 60).coerceIn(0, 23), (minuteOfDay % 60).coerceIn(0, 59))
    return time.format(formatter(if (use24Hour) "HH:mm" else "h:mm a"))
}
fun greetingForHour(hour: Int = LocalTime.now().hour): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Hello"
}
fun relativeDateLabel(epochDay: Long, today: LocalDate = LocalDate.now()): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(formatter("EEE, d MMM"))
    }
}
fun remainingLabel(
    epochDay: Long,
    minuteOfDay: Int? = null,
    use24Hour: Boolean = false,
    nowMillis: Long = System.currentTimeMillis()
): String {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val date = LocalDate.ofEpochDay(epochDay)
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, date)
    return when {
        days < -1 -> "${-days} days overdue"
        days == -1L -> "Overdue since yesterday"
        days == 0L && minuteOfDay != null -> "Due ${formatTime(minuteOfDay, use24Hour)}"
        days == 0L -> "Due today"
        days == 1L -> "Due tomorrow"
        else -> "${days} days remaining"
    }
}
