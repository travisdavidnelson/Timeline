package com.tdn.timeline

import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineClock
import com.tdn.timeline.util.TimelineInstant
import com.tdn.util.ModelBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class TimespanTest {

    private lateinit var clockScope: TimelineClock.Scope

    @Before
    fun fixClock() {
        clockScope = TimelineClock.useClock(Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC))
    }

    @After
    fun restoreClock() {
        clockScope.close()
    }

    private fun span(json: String): Timespan = ModelBuilder<TimespanHolder>().fromString(TimespanHolder::class.java, json)!!.timespan!!

    class TimespanHolder {
        var timespan: Timespan? = null
    }

    @Test
    fun readsStartEndAndApproximationFlags() {
        val s = span("""{"timespan": {"start": "100", "end": "200", "startApproximate": true}}""")
        assertEquals(TimeUtilities.getInstant("100"), s.start)
        assertEquals(TimeUtilities.getInstant("200"), s.getEnd())
        assertTrue(s.startApproximate)
        assertFalse(s.endApproximate)
    }

    @Test
    fun questionablePresenceOfApproximateFlagCountsEvenWhenFalse() {
        val s = span("""{"timespan": {"start": "100", "end": "200", "startApproximate": false, "endApproximate": false}}""")
        assertTrue(s.startApproximate)
        assertTrue(s.endApproximate)
    }

    @Test
    fun emptyEndIsTreatedAsMissing() {
        val s = span("""{"timespan": {"start": "100", "end": ""}}""")
        assertNull(s.getEnd())
    }

    @Test
    fun parsesDurationsInYearsMonthsWeeksAndDays() {
        assertEquals(731, span("""{"timespan": {"start": "1", "duration": "2y"}}""").durationDays)
        assertEquals(90, span("""{"timespan": {"start": "1", "duration": "3m"}}""").durationDays)
        assertEquals(14, span("""{"timespan": {"start": "1", "duration": "2w"}}""").durationDays)
        assertEquals(5, span("""{"timespan": {"start": "1", "duration": "5d"}}""").durationDays)
    }

    @Test
    fun questionableDurationWithoutKnownUnitIsZero() {
        assertEquals(0, span("""{"timespan": {"start": "1", "duration": "5"}}""").durationDays)
    }

    @Test
    fun durationWithoutStartOrEndIsApproximateAtBothEnds() {
        val s = span("""{"timespan": {"duration": "5d"}}""")
        assertTrue(s.startApproximate)
        assertTrue(s.endApproximate)
    }

    @Test
    fun unreadableDateBecomesNullWithoutError() {
        val s = span("""{"timespan": {"start": "unknown", "end": "200"}}""")
        assertNull(s.start)
        assertEquals(TimeUtilities.getInstant("200"), s.getEnd())
    }

    @Test
    fun endIsDerivedFromStartAndDuration() {
        val s = span("""{"timespan": {"start": "2000", "duration": "10d"}}""")
        val end = s.getEnd()!!
        assertEquals("10d", end.originalString)
        assertEquals(10, s.start!!.getDifferenceInDays(end))
        assertSame(end, s.getEnd())
    }

    @Test
    fun endIsNotDerivedWithoutStartOrDuration() {
        assertNull(Timespan().getEnd())
        val noDuration = Timespan().apply { start = TimeUtilities.getInstant(2000) }
        assertNull(noDuration.getEnd())
    }

    @Test
    fun durationIsDaysBetweenStartAndEnd() {
        val s = Timespan().apply {
            start = TimeUtilities.getInstant(2000)
            setEnd(TimeUtilities.getInstant(2001))
        }
        assertEquals(366, s.getDuration())
    }

    @Test
    fun openEndRunsToTheCurrentDate() {
        val s = Timespan().apply { start = TimeUtilities.getInstant(2026, 12, 20) }
        assertEquals(10, s.getDuration())
    }

    @Test
    fun durationIsClippedToTheHardStop() {
        val s = Timespan().apply {
            start = TimeUtilities.getInstant(2000)
            setEnd(TimeUtilities.getInstant(2010))
        }
        val hardStop = Timespan().apply {
            start = TimeUtilities.getInstant(2002)
            setEnd(TimeUtilities.getInstant(2005))
        }
        assertEquals(TimeUtilities.getInstant(2002).getDifferenceInDays(TimeUtilities.getInstant(2005)).toLong(), s.getDuration(hardStop))
    }

    @Test
    fun hardStopOutsideTheSpanDoesNotChangeIt() {
        val s = Timespan().apply {
            start = TimeUtilities.getInstant(2000)
            setEnd(TimeUtilities.getInstant(2010))
        }
        val hardStop = Timespan().apply {
            start = TimeUtilities.getInstant(1990)
            setEnd(TimeUtilities.getInstant(2020))
        }
        assertEquals(3653, s.getDuration(hardStop))
    }

    @Test
    fun questionableDurationIsCachedFromTheFirstCall() {
        val s = Timespan().apply {
            start = TimeUtilities.getInstant(2000)
            setEnd(TimeUtilities.getInstant(2010))
        }
        val narrow = Timespan().apply {
            start = TimeUtilities.getInstant(2002)
            setEnd(TimeUtilities.getInstant(2005))
        }
        val clipped = s.getDuration(narrow)
        assertEquals(clipped, s.getDuration())
    }

    @Test
    fun describesStartAndEndWithApproximation() {
        val s = Timespan().apply {
            start = TimeUtilities.getInstant("100 BC")
            setEnd(TimeUtilities.getInstant("50 BC"))
            startApproximate = true
        }
        assertEquals("c. 100 BC - 50 BC", s.toString())
        assertEquals("", Timespan().toString())
        val endOnly = Timespan().apply {
            setEnd(TimeUtilities.getInstant("50"))
            endApproximate = true
        }
        assertEquals(" - c. 50", endOnly.toString())
    }

    @Test
    fun explicitEndCanBeReplaced() {
        val s = Timespan()
        s.setEnd(TimeUtilities.getInstant(5))
        assertEquals(TimeUtilities.getInstant(5), s.getEnd())
        s.setEnd(null)
        assertNull(s.getEnd())
        assertEquals(TimelineInstant.NOW.year, 2026)
    }
}
