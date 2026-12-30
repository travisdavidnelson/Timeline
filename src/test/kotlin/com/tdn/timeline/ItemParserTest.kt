package com.tdn.timeline

import com.google.gson.JsonParser
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks how the legacy and recursive parsers turn JSON into item trees, including malformed entries. */
class ItemParserTest {

    private fun obj(json: String) = JsonParser.parseString(json).asJsonObject

    private fun history(json: String, resources: Map<String, String> = emptyMap()) =
        TimelineItemParser { name -> resources[name]?.let { obj(it) } }.parseHistory(obj(json))

    private fun timeline(json: String, resources: Map<String, String> = emptyMap()) =
        TimelineItemParser { name -> resources[name]?.let { obj(it) } }.parseTimeline(obj(json))

    @Test
    fun legacyParserSkipsEntriesThatAreNotObjects() {
        val parsed = history(
            """{"dynastyGroups": [4, {"dynasties": [5, {"people": [6,
                 {"name": "A", "importance": "major", "timespan": "bad", "titles": [7, {"name": "t"}]}]}]}]}""",
        )
        assertEquals(1, parsed.children.size)
        val dynasty = parsed.children[0].children[0]
        assertEquals(1, dynasty.children.size)
        val person = dynasty.children[0]
        assertEquals("A", person.name)
        assertNull(person.timespan)
        assertEquals(listOf("t"), person.children.map { it.name })
    }

    @Test
    fun legacyParserTreatsMissingOrNonArrayListsAsEmpty() {
        val parsed = history("""{"dynastyGroups": "none"}""")
        assertTrue(parsed.children.isEmpty())
        val group = history("""{"dynastyGroups": [{"name": "G", "dynasties": 3}]}""")
        assertTrue(group.children[0].children.isEmpty())
        val dynasty = history("""{"dynastyGroups": [{"dynasties": [{"name": "D", "people": {}}]}]}""")
        assertTrue(dynasty.children[0].children[0].children.isEmpty())
    }

    @Test
    fun legacyFlagsCanBeWrittenAsStringsOrOtherValues() {
        val parsed = history(
            """{"stackable": 3, "dynastyGroups": [{"pageBreak": 1, "dynasties": [
                 {"mark": "TRUE", "pageBreak": "false", "people": [{"name": "A", "pageBreak": "true"}]}]}]}""",
        )
        assertFalse(parsed.legacy!!.stackable)
        assertTrue(parsed.children[0].legacy!!.pageBreak)
        val dynasty = parsed.children[0].children[0]
        assertTrue(dynasty.legacy!!.mark)
        assertFalse(dynasty.legacy!!.pageBreak)
        assertTrue(dynasty.children[0].legacy!!.pageBreak)
    }

    @Test
    fun personWithoutImportanceIsMinor() {
        val parsed = history("""{"dynastyGroups": [{"dynasties": [{"people": [{"name": "A"}]}]}]}""")
        assertEquals(TimelineItem.MINOR, parsed.children[0].children[0].children[0].importance)
    }

    @Test
    fun recursiveParserSkipsEntriesThatAreNotObjectsAndReadsDrawAndAlign() {
        val parsed = history(
            """{"name": "R", "draw": "section", "align": "start", "children": [1, {"name": "K", "children": [2, {"name": "L"}]}],
                "backgroundEvents": [3, {"name": "B", "timespan": {"start": "1", "end": "2"}}]}""",
        )
        assertEquals(DrawKind.SECTION, parsed.draw)
        assertEquals(ItemAlign.START, parsed.align)
        assertEquals(listOf("K"), parsed.children.map { it.name })
        assertEquals(listOf("L"), parsed.children[0].children.map { it.name })
        assertEquals(listOf("B"), parsed.backgroundEvents.map { it.name })
        assertEquals(DrawKind.BACKGROUND, parsed.backgroundEvents[0].draw)
    }

    @Test
    fun recursiveHistoryWithoutDrawIsAGroup() {
        assertEquals(DrawKind.GROUP, history("""{"name": "R", "children": []}""").draw)
    }

    @Test
    fun resourcesSkipEmptyNamesAndMissingFiles() {
        val parsed = timeline(
            """{"name": "T", "resources": "a, , missing, b"}""",
            mapOf("a" to """{"name": "A", "children": []}""", "b" to """{"dynastyGroups": []}"""),
        )
        assertEquals(listOf("A", null), parsed.children.map { it.name })
        assertNull(parsed.children[0].legacy)
        assertEquals(LegacyKind.HISTORY, parsed.children[1].legacy!!.kind)
    }

    @Test
    fun historyFormatIsRecognisedByItsFields() {
        assertEquals(LegacyKind.HISTORY, history("""{"stackable": false}""").legacy!!.kind)
        assertEquals(LegacyKind.HISTORY, history("""{"name": "Only a name"}""").legacy!!.kind)
        assertEquals(LegacyKind.HISTORY, history("""{"align": "start", "dynastyGroups": []}""").legacy!!.kind)
        assertNull(history("""{"align": "start"}""").legacy)
        assertNull(history("""{"draw": "group"}""").legacy)
        assertNull(history("""{"resources": "x"}""").legacy)
    }

    @Test
    fun timelineConfigThatIsNotAnObjectIsReplacedByDefaults() {
        val parsed = timeline("""{"name": "T", "config": 5, "channels": []}""")
        assertEquals(0, parsed.config!!.pixelsPerYear)
    }

    @Test
    fun modelBuilderReadsHistoriesAndTimelinesAndIgnoresNonObjects() {
        val builder = ModelBuilder<TimelineItem>()
        val legacyHistory = builder.fromString(TimelineItem::class.java, """{"dynastyGroups": [{"name": "G"}]}""")!!
        assertEquals(LegacyKind.HISTORY, legacyHistory.legacy!!.kind)
        assertEquals("G", legacyHistory.children[0].name)

        val stackable = builder.fromString(TimelineItem::class.java, """{"stackable": true}""")!!
        assertTrue(stackable.legacy!!.stackable)

        val byAuthor = builder.fromString(TimelineItem::class.java, """{"author": "Someone", "children": [{"name": "C"}]}""")!!
        assertEquals("Someone", byAuthor.author)
        assertEquals("C", byAuthor.children[0].name)

        val recursive = builder.fromString(TimelineItem::class.java, """{"name": "R", "children": [{"name": "C"}]}""")!!
        assertEquals("C", recursive.children[0].name)

        val notObject = builder.fromString(TimelineItem::class.java, "[1, 2]")!!
        assertNull(notObject.name)
        assertTrue(notObject.children.isEmpty())
    }
}
