package com.tdn.timeline

import com.google.gson.JsonParser
import com.tdn.timeline.util.TimeUtilities
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {

    private fun parseTimeline(json: String): TimelineItem =
        TimelineItemParser().parseTimeline(JsonParser.parseString(json).asJsonObject)

    private fun parseHistory(json: String): TimelineItem =
        TimelineItemParser().parseHistory(JsonParser.parseString(json).asJsonObject)

    @Test
    fun missingFieldsKeepTheirDefaults() {
        val timeline = parseTimeline("{}")
        assertEquals(TimelineItem.DEFAULT_AUTHOR, timeline.author)
        assertNotNull(timeline.config)
        assertTrue(timeline.children.isEmpty())
        assertTrue(timeline.backgroundEvents.isEmpty())
        assertNull(timeline.name)
        assertNull(timeline.id)
        assertNull(timeline.timespan)
        val config = timeline.config!!
        assertEquals(100, config.majorTickYears)
        assertEquals(10, config.minorTickYears)
        assertEquals(10, config.topYearOffset)
        assertEquals(40, config.bottomYearOffset)
        assertEquals(0, config.pixelsPerYear)
        assertTrue(config.importanceHeights.isEmpty())

        val empty = TimelineItem()
        assertNull(empty.importance)
        assertTrue(empty.children.isEmpty())
        assertNull(empty.fate)
        assertEquals(DrawKind.HEADING, empty.effectiveDraw(null))
        assertEquals(DrawKind.OVERLAY, empty.effectiveDraw(DrawKind.BAR))
    }

    @Test
    fun readsTimelineFields() {
        val timeline = parseTimeline(
            """{"name": "T", "author": "A", "timespan": {"start": "10", "end": "20"},
               "config": {"xStart": 15, "pixelsPerYear": 3},
               "channels": [{"name": "C", "resources": "r1,r2"}]}""",
        )
        assertEquals("T", timeline.name)
        assertEquals("A", timeline.author)
        assertEquals(15, timeline.config!!.horizontalStart)
        assertEquals(3, timeline.config!!.pixelsPerYear)
        assertEquals(1, timeline.children.size)
        assertEquals("C", timeline.children[0].name)
        assertEquals("r1,r2", timeline.children[0].resources)
        assertEquals(DrawKind.SECTION, timeline.children[0].draw)
        assertEquals("T (10 - 20)", timeline.toString())
    }

    @Test
    fun readsLegacyHistoryStructureIntoUnifiedItems() {
        val history = parseHistory(
            """{"stackable": true, "backgroundEvents": [{"name": "B"}],
               "dynastyGroups": [{"name": "G", "pageBreak": false, "dynasties": [
                 {"name": "D", "mark": true, "people": [{"name": "P", "importance": "major", "fate": "F",
                   "titles": [{"name": "king"}], "foregroundEvents": [{"name": "battle", "style": "war"}]}]}]}]}""",
        )
        assertTrue(history.legacy!!.stackable)
        assertEquals("B", history.backgroundEvents[0].name)
        val group = history.children[0]
        assertFalse(group.legacy!!.pageBreak)
        val dynasty = group.children[0]
        assertTrue(dynasty.legacy!!.mark)
        assertEquals(DrawKind.HEADING, dynasty.draw)
        val person = dynasty.children[0]
        assertEquals(DrawKind.BAR, person.draw)
        assertEquals("major", person.importance)
        assertEquals("F", person.fate)
        assertEquals("king", person.children[0].name)
        assertEquals("king", person.children[0].style)
        assertEquals("war", person.children[1].style)
    }

    @Test
    fun questionableLegacyFieldIsIgnored() {
        val timeline = parseTimeline("""{"politicalDynastyGroups": [{"name": "G"}]}""")
        assertTrue(timeline.backgroundEvents.isEmpty())
    }

    @Test
    fun annotationIsAppendedToTheDescription() {
        val event = ModelBuilder<TimelineItem>().fromString(
            TimelineItem::class.java,
            """{"name": "E", "timespan": {"start": "5"}, "annotation": "note"}""",
        )!!
        assertEquals("E (5) note", event.tooltipText())
        assertEquals("E (5)", event.copy(annotation = null).tooltipText())
        assertEquals("E (5)", event.toString())
        assertEquals("null", TimelineItem().toString())
    }

    private fun spanItem(name: String, start: String?, end: String?): TimelineItem = TimelineItem(
        name = name,
        timespan = Timespan().apply {
            this.start = start?.let { TimeUtilities.getInstant(it) }
            setEnd(end?.let { TimeUtilities.getInstant(it) })
        },
    )

    @Test
    fun barTimespanIsInferredFromChildren() {
        val item = TimelineItem(
            name = "P",
            draw = DrawKind.BAR,
            children = listOf(
                spanItem("king", "100", "150"),
                spanItem("king", "120", "180"),
                spanItem("battle", "90", "110"),
            ),
        )
        val span = item.effectiveTimespan()!!
        assertEquals(TimeUtilities.getInstant("90"), span.start)
        assertEquals(TimeUtilities.getInstant("180"), span.getEnd())
    }

    @Test
    fun explicitTimespanIsKeptOverChildren() {
        val given = Timespan().apply { start = TimeUtilities.getInstant("1") }
        val item = TimelineItem(
            name = "P",
            timespan = given,
            children = listOf(spanItem("king", "100", "150")),
        )
        assertSame(given, item.effectiveTimespan())
    }

    @Test
    fun itemWithoutTimespanOrDatedChildrenHasNullEffectiveTimespan() {
        assertNull(TimelineItem(name = "Empty", draw = DrawKind.BAR).effectiveTimespan())
    }

    @Test
    fun firstTitleStartAndImportanceConstants() {
        assertNull(TimelineItem(name = "P").firstTitleStart())
        val item = TimelineItem(name = "P", children = listOf(spanItem("king", "100", "150")))
        assertEquals(TimeUtilities.getInstant("100"), item.firstTitleStart())
        assertEquals("transformational", TimelineItem.TRANSFORMATIONAL)
        assertEquals("major", TimelineItem.MAJOR)
        assertEquals("semimajor", TimelineItem.SEMI_MAJOR)
        assertEquals("minor", TimelineItem.MINOR)
        assertEquals("petty", TimelineItem.PETTY)
    }

    @Test
    fun drawKindAndAlignLookups() {
        for (kind in DrawKind.entries) {
            assertEquals(kind, DrawKind.fromJson(kind.jsonName))
        }
        assertNull(DrawKind.fromJson("unknown"))
        assertEquals(ItemAlign.START, ItemAlign.fromJson("start"))
        assertNull(ItemAlign.fromJson("end"))
    }
}
