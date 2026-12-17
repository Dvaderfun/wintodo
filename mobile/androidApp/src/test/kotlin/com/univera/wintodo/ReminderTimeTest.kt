package com.univera.wintodo

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReminderTimeTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(instant: String) = Clock.fixed(Instant.parse(instant), zone)

    @Test fun skippedSpringTimeAndPastTimesAreNotScheduled() {
        val clock = at("2026-03-08T05:00:00Z")
        val day = LocalDate.parse("2026-03-08")
        assertNull(futureReminder(day, LocalTime.of(2, 30), clock))
        assertNull(futureReminder(day, LocalTime.MIDNIGHT, clock))
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), futureReminder(day, LocalTime.of(3, 30), clock))
    }

    @Test fun repeatedAutumnHourChoosesTheFirstOccurrenceStillAhead() {
        val day = LocalDate.parse("2026-11-01")
        val time = LocalTime.of(1, 30)
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), futureReminder(day, time, at("2026-11-01T04:00:00Z")))
        assertEquals(Instant.parse("2026-11-01T06:30:00Z"), futureReminder(day, time, at("2026-11-01T05:45:00Z")))
        assertNull(futureReminder(day, time, at("2026-11-01T07:45:00Z")))
    }
}
