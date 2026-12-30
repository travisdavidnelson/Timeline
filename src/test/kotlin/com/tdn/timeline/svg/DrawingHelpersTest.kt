package com.tdn.timeline.svg

import com.tdn.timeline.Dynasty
import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.util.TimeUtilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.NoSuchElementException

/** Direct tests for the small drawing helpers that the snapshot projects do not exercise on their own. */
class DrawingHelpersTest {

    @Test
    fun laterInstantIgnoresMissingDates() {
        val early = TimeUtilities.getInstant(10)!!
        val late = TimeUtilities.getInstant(20)!!
        assertSame(late, TimelineScale.later(early, late))
        assertSame(early, TimelineScale.later(early, early))
        assertSame(early, TimelineScale.later(early, null))
        assertSame(late, TimelineScale.later(null, late))
        assertNull(TimelineScale.later(null, null))
    }

    @Test
    fun maskDependsOnWhichEndsAreApproximate() {
        assertEquals("fadeInMask", TimelineScale.maskName(startApproximate = true, endApproximate = false))
        assertEquals("fadeOutMask", TimelineScale.maskName(startApproximate = false, endApproximate = true))
        assertEquals("fadeInOutMask", TimelineScale.maskName(startApproximate = true, endApproximate = true))
        assertNull(TimelineScale.maskName(startApproximate = false, endApproximate = false))
    }

    @Test
    fun positionsAreMeasuredFromTheStartOfTheTimeline() {
        val scale = TimelineScale(365, 50, TimeUtilities.getInstant(1)!!)
        lateinit var x: Number
        com.tdn.timeline.captureOutput { x = scale.xOf(TimeUtilities.getInstant(3)) }
        // Two years after the start, at 365 pixels per year.
        assertEquals(50 + 2 * 365, x)
    }

    @Test
    fun lastPersonIsTheOneDrawnLowest() {
        val dynasty = Dynasty()
        val top = com.tdn.timeline.Person().apply { yStart = 10 }
        val bottom = com.tdn.timeline.Person().apply { yStart = 40 }
        dynasty.people.addAll(listOf(bottom, top))
        assertSame(bottom, DynastyRenderer.lastPersonOf(dynasty))
    }

    @Test
    fun dynastyWithoutPeopleHasNoLastPerson() {
        assertThrows(NoSuchElementException::class.java) { DynastyRenderer.lastPersonOf(Dynasty()) }
    }

    @Test
    fun gridSkipsTheNonExistentYearZero() {
        val config = TimelineConfig().apply {
            majorTickYears = 10
            minorTickYears = 1
        }
        val grid = TimelineGrid(
            config, TimeUtilities.getInstant("2 BC")!!, TimeUtilities.getInstant("2")!!, listOf(20, 100),
            { instant -> instant!!.year * 10 }, 7, 5, 6,
        )
        val drawn = grid.draw()
        assertEquals(false, drawn.contains(">0<"))
        // Year 0 is skipped, so the only major label is AD 1; the minor ticks either side are at x = -10 and x = 10.
        assertEquals(2, drawn.split(">AD 1<").size - 1)
        assertEquals(false, drawn.contains("BC"))
        assertEquals(true, drawn.contains("x1=\"-10\""))
        assertEquals(true, drawn.contains("x1=\"10\""))
        assertEquals(false, drawn.contains("x1=\"0\""))
    }
}
