package com.tdn.timeline.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TimelineInstantTest {

    private val a = TimeUtilities.getInstant("2000")!!
    private val b = TimeUtilities.getInstant("2001")!!

    @Test
    fun comparesByInstantOnly() {
        val sameInstantDifferentText = TimelineInstant("other text", a.instant, 1234)
        assertEquals(a, sameInstantDifferentText)
        assertEquals(a.hashCode(), sameInstantDifferentText.hashCode())
        assertNotEquals(a, b)
        assertFalse(a.equals("2000"))
        assertFalse(a.equals(null))
    }

    @Test
    fun ordersInstants() {
        assertTrue(a.isBefore(b))
        assertTrue(b.isAfter(a))
        assertFalse(a.isAfter(b))
        assertFalse(b.isBefore(a))
        assertEquals(366, a.getDifferenceInDays(b))
        assertEquals(-366, b.getDifferenceInDays(a))
        assertEquals(366, a.getDifferenceInDays(b.instant))
    }

    @Test
    fun describesOriginalTextAndInstant() {
        assertEquals("2000 <2000-01-01T00:00:00Z>", a.toString())
        val derived = TimelineInstant("10d", a.instant)
        assertEquals(0, derived.year)
        derived.year = 7
        assertEquals(7, derived.year)
    }

    @Test
    fun nowIsTodayAtMidnightUtc() {
        val today = LocalDate.now()
        val now = TimelineInstant.NOW
        assertEquals(today.year, now.year)
        assertEquals(TimeUtilities.getInstant(today.year, today.monthValue, today.dayOfMonth), now)
    }

    @Test
    fun clockOverrideFixesNowAndNameplateCalendarAndRestoresThem() {
        val before = TimelineInstant.NOW
        val clock = Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC)
        TimelineClock.useClock(clock).use {
            assertEquals(TimeUtilities.getInstant(2026, 12, 30), TimelineInstant.NOW)
            val calendar = TimelineClock.calendar()
            assertEquals(clock.millis(), calendar.timeInMillis)
            assertEquals("UTC", calendar.timeZone.id)
        }
        assertEquals(before, TimelineInstant.NOW)
        assertTrue(Math.abs(TimelineClock.calendar().timeInMillis - System.currentTimeMillis()) < 60_000)
    }

    @Test
    fun nestedClockOverridesRestoreTheOuterOverride() {
        val outer = Clock.fixed(Instant.parse("2000-06-15T00:00:00Z"), ZoneOffset.UTC)
        val inner = Clock.fixed(Instant.parse("1990-01-02T00:00:00Z"), ZoneOffset.UTC)
        TimelineClock.useClock(outer).use {
            val scope = TimelineClock.useClock(inner)
            assertEquals(1990, TimelineInstant.NOW.year)
            scope.close()
            scope.close()
            assertEquals(2000, TimelineInstant.NOW.year)
            assertEquals(outer.millis(), TimelineClock.calendar().timeInMillis)
        }
    }
}
