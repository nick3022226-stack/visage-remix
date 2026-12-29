package com.nixpix.visage.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Pure local-time policy for once-per-day, foreground bedtime checks. */
object BedtimePolicy {
    fun isDue(
        enabled: Boolean,
        bedtime: LocalTime,
        now: LocalDateTime,
        lastTriggeredDate: LocalDate?
    ): Boolean = enabled &&
        !now.toLocalTime().isBefore(bedtime) &&
        lastTriggeredDate != now.toLocalDate()
}
