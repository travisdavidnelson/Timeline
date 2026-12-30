package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks how recursive-format groups, headings, sections and backgrounds are placed. */
class RecursiveLayoutRendererTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private val legacyHistory = """{"name": "Old", "backgroundEvents": [{"name": "OldBand", "style": "era", "timespan": {"start": "10", "end": "90"}}],
        "dynastyGroups": [{"name": "G", "dynasties": [{"name": "OD", "people": [
          {"name": "OP", "importance": "major", "timespan": {"start": "20", "end": "50"}}]}]}]}"""

    @Test
    fun legacyHistoryInsideARecursiveGroupDrawsItsOwnBackgroundsAroundIt() {
        val svg = fixture.generate(
            fixture.timeline(""""children": [{"name": "Wrapper", "draw": "group", "children": [{"name": "Inner", "resources": "old"}]}]"""),
            mapOf("old" to legacyHistory),
        )
        val person = svg.bar("OP")
        val band = svg.bar("OldBand")
        val personTop = person.getAttribute("y").toInt()
        val personBottom = personTop + person.getAttribute("height").toInt()
        val bandTop = band.getAttribute("y").toInt()
        val bandBottom = bandTop + band.getAttribute("height").toInt()
        assertTrue("band $bandTop..$bandBottom should surround person $personTop..$personBottom", bandTop < personTop && bandBottom > personBottom)
        assertEquals("dynasty", svg.text("OD").getAttribute("class"))
    }

    @Test
    fun legacyHistoryInsideARecursiveSectionPutsItsBackgroundsBehindTheSection() {
        val svg = fixture.generate(
            fixture.timeline(""""children": [{"name": "Sec", "draw": "section", "resources": "old"}]"""),
            mapOf("old" to legacyHistory),
        )
        assertTrue(svg.hasBar("OP"))
        assertTrue(svg.hasBar("OldBand"))
        assertEquals("channel", svg.text("SEC").getAttribute("class"))
    }

    @Test
    fun groupsDrawTheirBackgroundsAndBackgroundChildrenBehindTheirBars() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Top", "draw": "group", "align": "start",
                     "backgroundEvents": [{"name": "GroupBand", "style": "era", "timespan": {"start": "5", "end": "100"}}],
                     "children": [
                       {"name": "InlineBand", "draw": "background", "style": "reign", "timespan": {"start": "10", "end": "50"}},
                       {"name": "Empty", "draw": "group", "children": []},
                       {"name": "A", "importance": "major", "timespan": {"start": "20", "end": "40"}},
                       {"name": "B", "importance": "major", "timespan": {"start": "40", "end": "60"}}
                     ]}
                ]""",
            ),
        )
        assertFalse(svg.hasText("TOP"))
        assertFalse(svg.hasText("EMPTY"))
        val a = svg.barY("A")
        val bBottom = svg.barY("B") + svg.bar("B").getAttribute("height").toInt()
        for (band in listOf("GroupBand", "InlineBand")) {
            val top = svg.barY(band)
            val bottom = top + svg.bar(band).getAttribute("height").toInt()
            assertTrue("$band $top..$bottom around $a..$bBottom", top < a && bottom > bBottom)
        }
        assertTrue(svg.text.startsWith("<!--"))
    }

    @Test
    fun groupAlignedToStartRestartsAtTheTopOfItsParent() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "First", "importance": "major", "timespan": {"start": "10", "end": "20"}},
                    {"name": "Aligned", "draw": "group", "align": "start", "children": [
                       {"name": "Second", "importance": "major", "timespan": {"start": "30", "end": "40"}}
                    ]}
                ]""",
            ),
        )
        assertEquals(svg.barY("First"), svg.barY("Second"))
    }

    @Test
    fun headingsTakeTheirPositionFromHeaderStartThenTimespanThenDescendants() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "ByHeader", "draw": "heading", "headerStart": "30", "timespan": {"start": "10", "end": "20"}, "align": "start", "children": [
                       {"name": "P1", "importance": "major", "timespan": {"start": "5", "end": "8"}}
                    ]},
                    {"name": "BySpan", "draw": "heading", "timespan": {"start": "40", "end": "50"}, "children": [
                       {"name": "P2", "importance": "major", "timespan": {"start": "5", "end": "8"}}
                    ]},
                    {"name": "ByDescendant", "children": [
                       {"name": "Band", "draw": "background", "style": "era", "timespan": {"start": "2", "end": "3"}},
                       {"name": "Undated", "children": []},
                       {"name": "Inner", "children": [
                          {"name": "Titled", "importance": "major", "children": [
                             {"name": "reign", "style": "reign", "timespan": {"start": "60", "end": "70"}}
                          ]}
                       ]}
                    ]},
                    {"name": "ByBarStart", "children": [
                       {"name": "Plain", "importance": "major", "timespan": {"start": "80", "end": "90"}}
                    ]},
                    {"name": "Nothing", "children": [{"name": "Deeper", "children": []}]}
                ]""",
            ),
        )
        fun yearX(year: Int) = 50 + Math.round((year - 1) * 365.25 * 10 / 365.25).toInt()
        assertEquals(yearX(30), svg.x("BYHEADER"))
        assertEquals(yearX(40), svg.x("BYSPAN"))
        assertEquals(yearX(60), svg.x("BYDESCENDANT"))
        assertEquals(yearX(80), svg.x("BYBARSTART"))
        assertEquals(yearX(1), svg.x("NOTHING"))
        assertTrue(svg.hasBar("Band"))
    }

    @Test
    fun headingWithoutDescendantDatesFallsBackToTheTimelineStart() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Later", "children": [
                       {"name": "EmptyGroup", "draw": "group", "children": [
                          {"name": "BandOnly", "draw": "background", "style": "era", "timespan": {"start": "70", "end": "75"}}
                       ]}
                    ]}
                ]""",
            ),
        )
        assertEquals(50, svg.x("LATER"))
        assertTrue(svg.hasText("EMPTYGROUP").not())
    }

    @Test
    fun backgroundChildrenOfAHeadingAreDrawnBehindIt() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Head", "children": [
                       {"name": "HeadBand", "draw": "background", "style": "era", "timespan": {"start": "10", "end": "90"}},
                       {"name": "Q", "importance": "major", "timespan": {"start": "20", "end": "40"}}
                    ]}
                ]""",
            ),
        )
        val top = svg.barY("HeadBand")
        val bottom = top + svg.bar("HeadBand").getAttribute("height").toInt()
        assertTrue(top < svg.y("HEAD"))
        assertTrue(bottom > svg.barY("Q"))
    }

    @Test
    fun sectionsHoldBackgroundChildren() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "Empty", "draw": "section", "children": []},
                    {"name": "Named", "draw": "section", "children": [
                       {"name": "OnlyBg", "draw": "background", "style": "era", "timespan": {"start": "2", "end": "4"}}
                    ]}
                ]""",
            ),
        )
        assertEquals("channel", svg.text("NAMED").getAttribute("class"))
        assertTrue(svg.hasBar("OnlyBg"))
        // An empty section still gets its label.
        assertEquals(2, svg.texts().count { it.getAttribute("class") == "channel" })
    }

    @Test
    fun sectionsWithoutANameAreRejected() {
        val result = fixture.validate(
            fixture.timeline(""""children": [{"draw": "section", "children": []}, {"name": "  ", "draw": "section"}]"""),
        )
        ProjectFixture.assertProblem(result, "Proj.json: children[0].name", "name is missing")
        ProjectFixture.assertProblem(result, "Proj.json: children[1].name", "name is missing")
    }

    @Test
    fun topLevelBackgroundItemsAreDrawnBehindTheWholeTimeline() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "LooseBand", "draw": "background", "style": "era", "timespan": {"start": "10", "end": "90"}},
                    {"name": "Loose", "importance": "major", "timespan": {"start": "20", "end": "40"}},
                    {"name": "LooseTwo", "importance": "major", "timespan": {"start": "50", "end": "70"}}
                ]""",
            ),
        )
        val band = svg.bar("LooseBand")
        assertEquals("20", band.getAttribute("y"))
        assertTrue(svg.hasBar("Loose"))
        assertTrue(svg.hasBar("LooseTwo"))
        assertTrue(svg.text.indexOf("id=\"LooseBand\"") < svg.text.indexOf("id=\"Loose\""))
    }

    @Test
    fun headingsDeeperThanFourUseTheSmallestFallbackStyle() {
        val svg = fixture.generate(
            fixture.timeline(
                """"children": [
                    {"name": "L1", "children": [{"name": "L2", "children": [{"name": "L3", "children": [{"name": "L4", "children": [
                       {"name": "L5", "children": [{"name": "Deep", "importance": "minor", "timespan": {"start": "2", "end": "4"}}]}
                    ]}]}]}]}
                ]""",
            ),
        )
        assertEquals("heading-5", svg.text("L5").getAttribute("class"))
        assertTrue(svg.text.contains(".heading-5 {font-family: serif; font-size: 9px; kerning: 1; stroke:none; fill:#555555;}"))
    }
}
