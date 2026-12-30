package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks how bars, their overlays and the backgrounds drawn on them are placed. */
class BarRendererTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun backgroundsOnABarAreDrawnBehindThatBarOnly() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Owner", "importance": "major", "timespan": {"start": "10", "end": "60"},
                     "backgroundEvents": [{"name": "Listed", "style": "era", "timespan": {"start": "5", "end": "70"}}],
                     "children": [
                       {"name": "ChildBand", "draw": "background", "style": "reign", "timespan": {"start": "20", "end": "30"}},
                       {"name": "reign", "style": "battle", "timespan": {"start": "30", "end": "40"}}
                     ]}
                ]""",
            ),
        )
        val bar = svg.bar("Owner")
        val top = bar.getAttribute("y").toInt()
        val bottom = top + bar.getAttribute("height").toInt()
        for (band in listOf("Listed", "ChildBand")) {
            assertEquals(top - 5, svg.barY(band))
            assertEquals(bottom + 5, svg.barY(band) + svg.bar(band).getAttribute("height").toInt())
        }
        assertTrue(svg.rects().any { it.getAttribute("class") == "battle" })
    }

    @Test
    fun barWithoutImportanceUsesTheMinorSize() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Default", "timespan": {"start": "10", "end": "60"}},
                    {"name": "Minor", "importance": "minor", "timespan": {"start": "10", "end": "60"}}
                ]""",
            ),
        )
        assertEquals(svg.bar("Minor").getAttribute("height"), svg.bar("Default").getAttribute("height"))
        assertEquals("10", svg.bar("Default").getAttribute("height"))
    }

    @Test
    fun legacyPersonBackgroundsAreDrawnBehindThePerson() {
        val history = """{"dynastyGroups": [{"dynasties": [{"name": "D", "people": [
            {"name": "Holder", "importance": "major", "timespan": {"start": "10", "end": "60"},
             "backgroundEvents": [{"name": "PersonBand", "style": "era", "timespan": {"start": "5", "end": "70"}}]}
        ]}]}]}"""
        val svg = fixture.generate(fixture.timeline(""""channels": [{"name": "C", "resources": "h"}]"""), mapOf("h" to history))
        val bar = svg.bar("Holder")
        assertEquals(bar.getAttribute("y").toInt() - 5, svg.barY("PersonBand"))
    }
}
