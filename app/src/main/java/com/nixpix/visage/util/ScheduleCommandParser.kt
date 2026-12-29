package com.nixpix.visage.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

/** Intents that can be handled locally without asking the language model. */
enum class ScheduleIntent {
    CREATE, PLAN_DAY, TODAY, TOMORROW, UPCOMING, NEXT, CANCEL, REMIND_NEXT
}

object ScheduleCommandParser {
    fun parse(input: String): ScheduleIntent? {
        val text = input.lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace(Regex("[^\\p{L}\\p{N}' ]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("visage ")
            .removePrefix("please ")
            .trim()

        return when {
            text == "schedule my day" -> ScheduleIntent.PLAN_DAY
            text == "visage schedule an event" ||
                text == "schedule an event" ||
                text == "add an event to my schedule" ||
                text == "add an event" ||
                text == "schedule an event to my schedule" -> ScheduleIntent.CREATE
            text == "cancel my scheduled event" ||
                text == "cancel my event" ||
                text == "cancel a scheduled event" ||
                text == "cancel the scheduled event" -> ScheduleIntent.CANCEL
            text == "remind me about my event" ||
                text == "remind me about an event" ||
                text == "remind me about my scheduled event" -> ScheduleIntent.REMIND_NEXT
            text.contains("schedule") && text.contains("today") -> ScheduleIntent.TODAY
            text.contains("schedule") && text.contains("tomorrow") -> ScheduleIntent.TOMORROW
            text.contains("what next") && text.contains("schedule") ||
                text.contains("what's next on my schedule") ||
                text.contains("what is next on my schedule") -> ScheduleIntent.NEXT
            text.contains("upcoming events") || text == "read my upcoming events" ||
                text == "what are my upcoming events" -> ScheduleIntent.UPCOMING
            else -> null
        }
    }
}

sealed class ScheduleTimeParse {
    data class Ready(val startAtMillis: Long) : ScheduleTimeParse()
    data class NeedDate(val time: LocalTime) : ScheduleTimeParse()
    data class NeedTime(val date: LocalDate) : ScheduleTimeParse()
    data class AmbiguousTime(val date: LocalDate?, val hour: Int, val minute: Int) : ScheduleTimeParse()
    data class Invalid(val message: String) : ScheduleTimeParse()
}

/**
 * Parses local-language date/time phrases without guessing a missing date or AM/PM.
 * Relative days use the device's current timezone and clock.
 */
object ScheduleDateTimeParser {
    private data class DateMatch(
        val date: LocalDate?,
        val range: IntRange?,
        val weekday: Boolean = false,
        val explicitThisWeek: Boolean = false,
        val error: String? = null
    )

    private data class TimeMatch(
        val time: LocalTime? = null,
        val ambiguousHour: Int? = null,
        val minute: Int = 0,
        val error: String? = null
    )

    private val weekdayRegex = Regex("(?i)\\b(?:(next|this)\\s+)?(monday|mon|tuesday|tue|tues|wednesday|wed|thursday|thu|thur|thurs|friday|fri|saturday|sat|sunday|sun)\\b")
    private val isoDateRegex = Regex("\\b(20\\d{2})-(\\d{1,2})-(\\d{1,2})\\b")
    private val numericDateRegex = Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b")
    private val monthDateRegex = Regex("(?i)\\b(january|jan|february|feb|march|mar|april|apr|may|june|jun|july|jul|august|aug|september|sep|sept|october|oct|november|nov|december|dec)\\.?\\s+(\\d{1,2})(?:,?\\s+(20\\d{2}))?\\b")
    private val timeRegex = Regex("(?i)(?:\\bat\\s*)?(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?")
    private val monthNumbers = mapOf(
        "jan" to 1, "january" to 1, "feb" to 2, "february" to 2, "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4, "may" to 5, "jun" to 6, "june" to 6, "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8, "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10, "nov" to 11, "november" to 11, "dec" to 12, "december" to 12
    )

    fun parse(input: String, now: ZonedDateTime = ZonedDateTime.now()): ScheduleTimeParse {
        val raw = input.trim().replace('’', '\'')
        val dateMatch = findDate(raw, now.toLocalDate())
        if (dateMatch.error != null) return ScheduleTimeParse.Invalid(dateMatch.error)
        val withoutDate = dateMatch.range?.let { raw.removeRange(it.first, it.last + 1) } ?: raw
        val timeMatch = findTime(withoutDate)
        if (timeMatch.error != null) return ScheduleTimeParse.Invalid(timeMatch.error)

        val date = dateMatch.date
        val time = timeMatch.time
        val ambiguousHour = timeMatch.ambiguousHour
        if (ambiguousHour != null) {
            return ScheduleTimeParse.AmbiguousTime(date, ambiguousHour, timeMatch.minute)
        }
        if (date == null && time == null) {
            return ScheduleTimeParse.Invalid("Tell me a date and a time, such as “tomorrow at 4 PM.”")
        }
        if (date == null) return ScheduleTimeParse.NeedDate(time!!)
        if (time == null) return ScheduleTimeParse.NeedTime(date)

        var resolvedDate = date
        var start = resolvedDate.atTime(time).atZone(now.zone)
        if (!start.isAfter(now) && dateMatch.weekday && !dateMatch.explicitThisWeek) {
            resolvedDate = resolvedDate.plusWeeks(1)
            start = resolvedDate.atTime(time).atZone(now.zone)
        }
        if (!start.isAfter(now)) {
            return ScheduleTimeParse.Invalid("That time is in the past. What future date and time should I use?")
        }
        return ScheduleTimeParse.Ready(start.toInstant().toEpochMilli())
    }

    fun resolveAmbiguous(
        date: LocalDate?, hour: Int, minute: Int, isPm: Boolean, now: ZonedDateTime = ZonedDateTime.now()
    ): ScheduleTimeParse {
        if (hour !in 1..12 || minute !in 0..59) {
            return ScheduleTimeParse.Invalid("I couldn't understand that time. Please give me a time such as 4 PM.")
        }
        val hour24 = when {
            isPm && hour != 12 -> hour + 12
            !isPm && hour == 12 -> 0
            else -> hour
        }
        val time = LocalTime.of(hour24, minute)
        if (date == null) return ScheduleTimeParse.NeedDate(time)
        val start = date.atTime(time).atZone(now.zone)
        return if (start.isAfter(now)) ScheduleTimeParse.Ready(start.toInstant().toEpochMilli())
        else ScheduleTimeParse.Invalid("That time is in the past. What future date and time should I use?")
    }

    private fun findDate(raw: String, today: LocalDate): DateMatch {
        for ((word, date) in listOf("today" to today, "tomorrow" to today.plusDays(1))) {
            val match = Regex("(?i)\\b$word\\b").find(raw)
            if (match != null) return DateMatch(date, match.range)
        }

        val iso = isoDateRegex.find(raw)
        if (iso != null) {
            val date = runCatching {
                LocalDate.of(iso.groupValues[1].toInt(), iso.groupValues[2].toInt(), iso.groupValues[3].toInt())
            }.getOrNull() ?: return DateMatch(null, iso.range, error = "That date isn't valid. Which future date should I use?")
            return DateMatch(date, iso.range)
        }

        val monthMatch = monthDateRegex.find(raw)
        if (monthMatch != null) {
            val month = monthNumbers[monthMatch.groupValues[1].lowercase(Locale.ROOT).removeSuffix(".")] ?: 0
            val day = monthMatch.groupValues[2].toIntOrNull() ?: 0
            val year = monthMatch.groupValues[3].toIntOrNull() ?: today.year
            var date = runCatching { LocalDate.of(year, month, day) }.getOrNull()
                ?: return DateMatch(null, monthMatch.range, error = "That calendar date isn't valid. Please give me another date.")
            if (monthMatch.groupValues[3].isEmpty() && date.isBefore(today)) date = date.plusYears(1)
            return DateMatch(date, monthMatch.range)
        }

        val numeric = numericDateRegex.find(raw)
        if (numeric != null) {
            val month = numeric.groupValues[1].toIntOrNull() ?: 0
            val day = numeric.groupValues[2].toIntOrNull() ?: 0
            val givenYear = numeric.groupValues[3]
            var year = givenYear.toIntOrNull() ?: today.year
            if (givenYear.length == 2) year += 2000
            var date = runCatching { LocalDate.of(year, month, day) }.getOrNull()
                ?: return DateMatch(null, numeric.range, error = "That calendar date isn't valid. Please give me another date.")
            if (givenYear.isEmpty() && date.isBefore(today)) date = date.plusYears(1)
            return DateMatch(date, numeric.range)
        }

        val weekday = weekdayRegex.find(raw)
        if (weekday != null) {
            val qualifier = weekday.groupValues[1].lowercase(Locale.ROOT)
            val day = dayOfWeek(weekday.groupValues[2])
                ?: return DateMatch(null, weekday.range, error = "I couldn't identify that weekday.")
            var offset = (day.value - today.dayOfWeek.value + 7) % 7
            if (qualifier == "next" && offset == 0) offset = 7
            if (qualifier == "this" && offset == 0) offset = 0
            val date = today.plusDays(offset.toLong())
            return DateMatch(date, weekday.range, weekday = true, explicitThisWeek = qualifier == "this")
        }
        return DateMatch(null, null)
    }

    private fun dayOfWeek(value: String): DayOfWeek? = when (value.lowercase(Locale.ROOT).take(3)) {
        "mon" -> DayOfWeek.MONDAY
        "tue" -> DayOfWeek.TUESDAY
        "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY
        "sat" -> DayOfWeek.SATURDAY
        "sun" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun findTime(text: String): TimeMatch {
        val trimmed = text.trim()
        val matches = timeRegex.findAll(trimmed).toList()
        val match = matches.firstOrNull { candidate ->
            val value = candidate.value
            val hasAt = Regex("(?i)\\bat\\s*").containsMatchIn(value)
            val hasColon = candidate.groupValues[2].isNotEmpty()
            val hasMeridiem = candidate.groupValues[3].isNotEmpty()
            hasAt || hasColon || hasMeridiem || trimmed.matches(Regex("\\d{1,2}"))
        } ?: return TimeMatch()
        val hour = match.groupValues[1].toIntOrNull() ?: return TimeMatch(error = "I couldn't understand that time.")
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val meridiem = match.groupValues[3].lowercase(Locale.ROOT).replace(".", "")
        if (minute !in 0..59) return TimeMatch(error = "Minutes must be between 00 and 59. What time should I use?")
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return TimeMatch(error = "Please give the time using a 12-hour value, such as 4 PM.")
            val isPm = meridiem.startsWith("p")
            val hour24 = when {
                isPm && hour != 12 -> hour + 12
                !isPm && hour == 12 -> 0
                else -> hour
            }
            return TimeMatch(time = LocalTime.of(hour24, minute))
        }
        if (hour !in 0..23) return TimeMatch(error = "That hour isn't valid. What time should I use?")
        if (hour in 1..12) {
            return TimeMatch(ambiguousHour = hour, minute = minute)
        }
        return TimeMatch(time = LocalTime.of(hour, minute))
    }
}
