package com.nixpix.visage.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BedtimePolicyTest {
    private val bedtime = LocalTime.of(22, 0)
    private val today = LocalDate.of(2026, 12, 28)

    @Test
    fun triggersAtOrAfterBedtimeOnlyOncePerLocalDay() {
        assertFalse(BedtimePolicy.isDue(true, bedtime, LocalDateTime.of(today, LocalTime.of(21, 59)), null))
        assertTrue(BedtimePolicy.isDue(true, bedtime, LocalDateTime.of(today, bedtime), null))
        assertTrue(BedtimePolicy.isDue(true, bedtime, LocalDateTime.of(today, LocalTime.of(23, 10)), today.minusDays(1)))
        assertFalse(BedtimePolicy.isDue(true, bedtime, LocalDateTime.of(today, LocalTime.of(23, 10)), today))
    }

    @Test
    fun disabledBedtimeNeverTriggers() {
        assertFalse(BedtimePolicy.isDue(false, bedtime, LocalDateTime.of(today, LocalTime.of(23, 0)), null))
    }
}
