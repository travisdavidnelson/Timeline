package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks the legacy layout flags: stackable, pageBreak and mark. */
class LegacyLayoutRendererTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private fun history(stackable: String) = """{"name": "H", "stackable": $stackable, "dynastyGroups": [
        {"name": "G1", "pageBreak": false, "dynasties": [
          {"name": "D1", "mark": true, "people": [{"name": "A", "importance": "major", "timespan": {"start": "2", "end": "9"}}]},
          {"name": "D2", "pageBreak": true, "people": [
             {"name": "B", "importance": "major", "timespan": {"start": "3", "end": "8"}},
             {"name": "B2", "importance": "major", "pageBreak": true, "timespan": {"start": "3", "end": "8"}}
          ]}
        ]},
        {"name": "G2", "pageBreak": "false", "dynasties": [
          {"name": "D3", "pageBreak": "no", "people": [
             {"name": "C", "importance": "major", "timespan": {"start": "4", "end": "7"},
              "titles": [{"name": "reign", "timespan": {"start": "6", "end": "7"}}]}
          ]}
        ]}
      ]}"""

    private fun draw(stackable: String) =
        fixture.generate(fixture.timeline(""""channels": [{"name": "Chan", "resources": "h"}]"""), mapOf("h" to history(stackable)))

    @Test
    fun pageBreakAndMarkFlagsPlaceDynasties() {
        val svg = draw("false")
        for (name in listOf("A", "B", "B2", "C")) assertTrue(name, svg.hasBar(name))
        // A person with pageBreak restarts at the top of its dynasty, beside the previous person.
        assertEquals(svg.barY("B"), svg.barY("B2"))
        // D2 has pageBreak, so it starts at the mark set by D1 rather than below D1.
        assertTrue(svg.y("D2") < svg.barY("B"))
        // The dynasty label of D3 starts at its first title.
        val yearX = 50 + Math.round((6 - 1) * 10.0).toInt()
        assertEquals(yearX, svg.x("D3"))
    }

    @Test
    fun stackableHistoriesKeepTheirGroupsSideBySide() {
        val stacked = draw("true")
        val paged = draw("false")
        for (name in listOf("A", "B", "C")) assertTrue(name, stacked.hasBar(name))
        // G2 has pageBreak false, so in both cases its people follow G1 instead of restarting at the top.
        assertTrue(paged.barY("C") > paged.barY("A"))
        assertTrue(stacked.barY("C") > stacked.barY("A"))
        // A stackable history keeps the channel's initial dynasty position, below the top of the channel.
        assertTrue("stacked ${stacked.barY("A")} vs paged ${paged.barY("A")}", stacked.barY("A") > paged.barY("A"))
        assertEquals(paged.barY("A"), paged.barY("B"))
    }

    @Test
    fun dynastyWhosePeopleCannotBeDrawnStillGetsItsLabel() {
        val history = """{"dynastyGroups": [{"dynasties": [
            {"name": "Ghost", "people": [{"name": "Odd", "importance": "minor", "timespan": {"start": "2", "end": "9"}}]}
        ]}]}"""
        // Importance settings are present, so this draws normally; the label is placed from the person.
        val svg = fixture.generate(fixture.timeline(""""channels": [{"name": "Chan", "resources": "h"}]"""), mapOf("h" to history))
        assertTrue(svg.hasText("GHOST"))
        assertTrue(svg.hasBar("Odd"))
    }
}
