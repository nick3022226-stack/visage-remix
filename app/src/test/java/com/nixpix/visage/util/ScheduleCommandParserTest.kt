package com.nixpix.visage.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleCommandParserTest {
    private val zone = ZoneId.of("America/New_York")
    private val now = ZonedDateTime.of(2026, 12, 27, 10, 0, 0, 0, zone)

    @Test
    fun recognizesRequestedVoiceCommands() {
        assertEquals(ScheduleIntent.CREATE, ScheduleCommandParser.parse("Visage, schedule an event."))
        assertEquals(ScheduleIntent.TODAY, ScheduleCommandParser.parse("What's my schedule today?"))
        assertEquals(ScheduleIntent.TOMORROW, ScheduleCommandParser.parse("Show me tomorrow's schedule."))
        assertEquals(ScheduleIntent.CREATE, ScheduleCommandParser.parse("Add an event to my schedule."))
        assertEquals(ScheduleIntent.REMIND_NEXT, ScheduleCommandParser.parse("Remind me about my event."))
        assertEquals(ScheduleIntent.CANCEL, ScheduleCommandParser.parse("Cancel my scheduled event."))
        assertEquals(ScheduleIntent.NEXT, ScheduleCommandParser.parse("What's next on my schedule?"))
        assertEquals(ScheduleIntent.PLAN_DAY, ScheduleCommandParser.parse("Schedule my day."))
        assertEquals(ScheduleIntent.UPCOMING, ScheduleCommandParser.parse("Read my upcoming events."))
        assertEquals(null, ScheduleCommandParser.parse("Tell me a joke."))
    }

    @Test
    fun parsesRelativeAndExplicitFutureDateTimesInDeviceZone() {
        assertReady("tomorrow at 4 PM", LocalDate.of(2026, 12, 28), LocalTime.of(16, 0))
        assertReady("today at 5:30 PM", LocalDate.of(2026, 12, 27), LocalTime.of(17, 30))
        assertReady("next Friday at 4 PM", LocalDate.of(2027, 1, 1), LocalTime.of(16, 0))
        assertReady("January 4, 2027 at 16:30", LocalDate.of(2027, 1, 4), LocalTime.of(16, 30))
        assertReady("2027-01-04 at 16:00", LocalDate.of(2027, 1, 4), LocalTime.of(16, 0))
        assertReady("12/30/2026 at 3 PM", LocalDate.of(2026, 12, 30), LocalTime.of(15, 0))
    }

    @Test
    fun asksForMissingDateTimeOrAmPmInsteadOfGuessing() {
        val dateOnly = ScheduleDateTimeParser.parse("tomorrow", now)
        assertEquals(LocalDate.of(2026, 12, 28), (dateOnly as ScheduleTimeParse.NeedTime).date)
        val timeOnly = ScheduleDateTimeParser.parse("4 PM", now)
        assertEquals(LocalTime.of(16, 0), (timeOnly as ScheduleTimeParse.NeedDate).time)
        val ambiguous = ScheduleDateTimeParser.parse("tomorrow at 4", now) as ScheduleTimeParse.AmbiguousTime
        assertEquals(LocalDate.of(2026, 12, 28), ambiguous.date)
        assertEquals(4, ambiguous.hour)
        assertEquals(
            LocalDate.of(2026, 12, 28).atTime(16, 0).atZone(zone).toInstant().toEpochMilli(),
            (ScheduleDateTimeParser.resolveAmbiguous(ambiguous.date, ambiguous.hour, ambiguous.minute, true, now) as ScheduleTimeParse.Ready).startAtMillis
        )
    }

    @Test
    fun rejectsInvalidAndPastTimes() {
        val invalidDate = ScheduleDateTimeParser.parse("February 30 at 4 PM", now) as ScheduleTimeParse.Invalid
        assertTrue(invalidDate.message.contains("valid"))
        val past = ScheduleDateTimeParser.parse("today at 8 AM", now) as ScheduleTimeParse.Invalid
        assertTrue(past.message.contains("past"))
    }

    private fun assertReady(text: String, date: LocalDate, time: LocalTime) {
        val result = ScheduleDateTimeParser.parse(text, now) as ScheduleTimeParse.Ready
        val expected = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, result.startAtMillis)
        assertEquals(Instant.ofEpochMilli(expected), Instant.ofEpochMilli(result.startAtMillis))
    }
}
