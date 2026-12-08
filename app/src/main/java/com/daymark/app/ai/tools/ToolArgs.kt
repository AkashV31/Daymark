package com.daymark.app.ai.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Typed, validating access to a tool's JSON arguments. Absent keys and JSON nulls read as
 * "not provided"; present-but-malformed values abort the tool with INVALID_ARGUMENT.
 */
class ToolArgs(val raw: JsonObject) {
    fun has(key: String): Boolean = raw.containsKey(key) && raw[key] !is JsonNull

    fun string(key: String): String? {
        if (!has(key)) return null
        val primitive = raw[key] as? JsonPrimitive
        if (primitive == null || !primitive.isString) invalidArgument(key, "must be a string.")
        return primitive.content
    }

    /** A trimmed string, or null when absent or blank. */
    fun text(key: String): String? = string(key)?.trim()?.takeIf(String::isNotEmpty)

    fun requireText(key: String): String =
        text(key) ?: invalidArgument(key, "a non-empty value is required.")

    fun int(key: String, range: IntRange? = null): Int? {
        if (!has(key)) return null
        val primitive = raw[key] as? JsonPrimitive ?: invalidArgument(key, "must be an integer.")
        // Some models send integers as "30" or 30.0; accept those when unambiguous.
        val value = primitive.intOrNull
            ?: primitive.doubleOrNull?.takeIf { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()
            ?: primitive.content.trim().toIntOrNull()
            ?: invalidArgument(key, "must be an integer.")
        if (range != null && value !in range) {
            invalidArgument(key, "must be between ${range.first} and ${range.last}.")
        }
        return value
    }

    fun bool(key: String): Boolean? {
        if (!has(key)) return null
        val primitive = raw[key] as? JsonPrimitive ?: invalidArgument(key, "must be true or false.")
        return primitive.booleanOrNull
            ?: when (primitive.content.trim().lowercase(Locale.ROOT)) {
                "true", "yes" -> true
                "false", "no" -> false
                else -> invalidArgument(key, "must be true or false.")
            }
    }

    fun enum(key: String, allowed: Collection<String>): String? {
        val value = text(key)?.uppercase(Locale.ROOT)?.replace(' ', '_') ?: return null
        if (value !in allowed) invalidArgument(key, "must be one of ${allowed.joinToString()}.")
        return value
    }

    fun date(key: String): LocalDate? {
        val value = text(key) ?: return null
        return parseIsoDate(value) ?: invalidArgument(key, "use a real date in YYYY-MM-DD format.")
    }

    fun requireDate(key: String): LocalDate =
        date(key) ?: invalidArgument(key, "a date in YYYY-MM-DD format is required.")

    /** Minutes after midnight from "HH:mm" (also accepts "H:mm"). */
    fun minuteOfDay(key: String): Int? {
        val value = text(key) ?: return null
        return parseMinuteOfDay(value) ?: invalidArgument(key, "use a 24-hour time in HH:mm format.")
    }

    fun stringList(key: String): List<String>? {
        if (!has(key)) return null
        return when (val element = raw[key]) {
            is JsonArray -> element.map { item ->
                val primitive = item as? JsonPrimitive
                if (primitive == null || !primitive.isString) invalidArgument(key, "must be a list of strings.")
                primitive.content.trim()
            }.filter(String::isNotEmpty)
            // Tolerate a single comma-separated string from weaker models.
            is JsonPrimitive -> if (element.isString) {
                element.content.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
            } else invalidArgument(key, "must be a list of strings.")
            else -> invalidArgument(key, "must be a list of strings.")
        }
    }

    fun intList(key: String, range: IntRange? = null): List<Int>? {
        if (!has(key)) return null
        val element = raw[key]
        val items = when (element) {
            is JsonArray -> element.toList()
            is JsonPrimitive -> listOf(element)
            else -> invalidArgument(key, "must be a list of integers.")
        }
        return items.map { item ->
            val value = (item as? JsonPrimitive)?.let { it.intOrNull ?: it.content.trim().toIntOrNull() }
                ?: invalidArgument(key, "must be a list of integers.")
            if (range != null && value !in range) {
                invalidArgument(key, "values must be between ${range.first} and ${range.last}.")
            }
            value
        }
    }

    fun weekdays(key: String): Set<DayOfWeek>? = stringList(key)?.map { token ->
        parseWeekday(token) ?: invalidArgument(key, "use weekday names like MON, TUE, WED.")
    }?.toSet()

    companion object {
        private val TIME_PATTERN = Regex("\\d{1,2}:\\d{2}")

        fun parseIsoDate(value: String): LocalDate? = try {
            LocalDate.parse(value).takeIf { it.toString() == value }
        } catch (_: DateTimeParseException) {
            null
        }

        fun parseMinuteOfDay(value: String): Int? {
            if (!value.matches(TIME_PATTERN)) return null
            val (hour, minute) = value.split(':').map(String::toInt)
            if (hour !in 0..23 || minute !in 0..59) return null
            return hour * 60 + minute
        }

        fun parseWeekday(token: String): DayOfWeek? {
            val normalized = token.trim().uppercase(Locale.ROOT)
            if (normalized.length < 2) return null
            return DayOfWeek.entries.firstOrNull { it.name.startsWith(normalized.take(3)) }
        }
    }
}

internal fun formatMinute(minute: Int): String =
    "%02d:%02d".format(Locale.ROOT, minute / 60, minute % 60)

internal fun minuteToLocalTime(minute: Int): LocalTime = LocalTime.of(minute / 60, minute % 60)

private val TOKEN_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")

internal fun String.titleTokens(): Set<String> =
    Normalizer.normalize(this, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .split(TOKEN_SEPARATOR)
        .filter(String::isNotBlank)
        .toSet()

internal fun String.normalizedTitle(): String =
    Normalizer.normalize(this, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .trim()
        .split(TOKEN_SEPARATOR)
        .filter(String::isNotBlank)
        .joinToString(" ")

sealed interface Resolution<out T> {
    data class Found<T>(val item: T) : Resolution<T>
    data class Ambiguous<T>(val candidates: List<T>) : Resolution<T>
    data object NotFound : Resolution<Nothing>
}

/**
 * Resolves one item by exact ID, else by title words. Every query word must appear in the
 * title; when several titles match, an exact (normalized) title match wins.
 */
fun <T> resolveByIdOrTitle(
    items: List<T>,
    id: String?,
    titleQuery: String?,
    idOf: (T) -> String,
    titleOf: (T) -> String
): Resolution<T> {
    if (!id.isNullOrBlank()) {
        items.firstOrNull { idOf(it) == id.trim() }?.let { return Resolution.Found(it) }
        // Models sometimes pass a title in the ID field; fall through to title matching.
    }
    val query = titleQuery?.takeIf(String::isNotBlank) ?: id?.takeIf(String::isNotBlank) ?: return Resolution.NotFound
    val tokens = query.titleTokens()
    if (tokens.isEmpty()) return Resolution.NotFound
    val matches = items.filter { titleOf(it).titleTokens().containsAll(tokens) }
    return when {
        matches.isEmpty() -> Resolution.NotFound
        matches.size == 1 -> Resolution.Found(matches.single())
        else -> {
            val exact = matches.filter { titleOf(it).normalizedTitle() == query.normalizedTitle() }
            if (exact.size == 1) Resolution.Found(exact.single()) else Resolution.Ambiguous(matches)
        }
    }
}
