package com.tdn.timeline

import com.google.gson.JsonParser
import com.tdn.timeline.util.TimeUtilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the derived values of a timeline item: inferred timespans, title starts and tooltips. */
class TimelineItemTest {

    private fun parse(json: String) = TimelineItemParser().parseHistory(JsonParser.parseString(json).asJsonObject)

    @Test
    fun firstTitleStartComesFromTheFirstTitleOrOverlay() {
        val legacy = parse(
            """{"dynastyGroups": [{"dynasties": [{"people": [
                 {"name": "P", "foregroundEvents": [{"name": "battle", "timespan": {"start": "9", "end": "10"}}],
                  "titles": [{"name": "king", "timespan": {"start": "4", "end": "8"}}]}]}]}]}""",
        )
        val person = legacy.children[0].children[0].children[0]
        assertEquals(TimeUtilities.getInstant("4"), person.firstTitleStart())

        val recursive = parse(
            """{"children": [{"name": "R", "timespan": {"start": "1", "end": "20"}, "children": [
                 {"name": "Band", "draw": "background", "timespan": {"start": "2", "end": "3"}},
                 {"name": "reign", "timespan": {"start": "6", "end": "9"}}]}]}""",
        )
        assertEquals(TimeUtilities.getInstant("6"), recursive.children[0].firstTitleStart())
        assertNull(recursive.children[0].children[0].firstTitleStart())
    }

    @Test
    fun tooltipShowsTheSpanAndAnnotation() {
        val item = TimelineItem(name = "P", annotation = "note")
        assertEquals("P note", item.tooltipText())
        val dated = TimelineItem(name = "P", timespan = Timespan().apply { start = TimeUtilities.getInstant("5") })
        assertEquals("P (5)", dated.tooltipText())
        assertEquals("P", TimelineItem(name = "P").tooltipText(null))
    }

    @Test
    fun timespanIsInferredFromDescendantsWhenMissing() {
        val tree = parse(
            """{"children": [{"name": "Top", "children": [
                 {"name": "Undated", "children": [{"name": "A", "timespan": {"start": "10", "end": "20"}}]},
                 {"name": "B", "timespan": {"start": "5", "end": "8"}},
                 {"name": "C", "timespan": {"start": "30", "duration": "2y"}}
               ]}]}""",
        )
        val top = tree.children[0]
        val inferred = top.effectiveTimespan()!!
        assertEquals(TimeUtilities.getInstant("5"), inferred.start)
        assertEquals(TimeUtilities.getInstant("30")!!.instant.plus(731, java.time.temporal.ChronoUnit.DAYS), inferred.getEnd()!!.instant)
        assertEquals(TimeUtilities.getInstant("5"), tree.children[0].children[1].effectiveTimespan()!!.start)
        assertNull(TimelineItem(name = "none").effectiveTimespan())
    }

    @Test
    fun drawAndAlignNamesAreReadFromJson() {
        assertEquals(DrawKind.OVERLAY, DrawKind.fromJson("overlay"))
        assertNull(DrawKind.fromJson("banner"))
        assertEquals(ItemAlign.START, ItemAlign.fromJson("start"))
        assertNull(ItemAlign.fromJson("end"))
        assertFalse(Approximation.Exact.isApproximate)
        assertTrue(Approximation.Default.isApproximate)
    }

    @Test
    fun invalidDefaultApproximationInConfigIsIgnored() {
        val config = TimelineConfig()
        assertNull(config.defaultApproximation())
        config.approximateDuration = "soon"
        assertNull(config.defaultApproximation())
        config.approximateDuration = " 3y "
        assertEquals("3y", config.defaultApproximation()!!.text)
    }
}
