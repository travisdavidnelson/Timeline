package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Regression checks for recursive-format bugs found while adding tests. */
class RecursiveBugFixTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun barInfersItsDatesFromAResourceUsedForTheFirstTime() {
        val result = fixture.validate(
            fixture.timeline(""""children": [{"name": "FromResource", "draw": "bar", "resources": "dated"}]"""),
            mapOf("dated" to """{"name": "Dated", "timespan": {"start": "10", "end": "20"}, "children": []}"""),
        )
        assertNoProblem(result, "no children with dates")

        val nested = fixture.validate(
            fixture.timeline(""""children": [{"name": "ViaNested", "draw": "bar", "resources": "outer"}]"""),
            mapOf(
                "outer" to """{"name": "Outer", "resources": "inner", "children": []}""",
                "inner" to """{"name": "Inner", "children": [{"name": "D", "timespan": {"start": "2", "end": "6"}}]}""",
            ),
        )
        assertNoProblem(nested, "no children with dates")
    }

    @Test
    fun barWithResourceDatesIsDrawn() {
        val svg = fixture.generate(
            fixture.timeline(""""children": [{"name": "FromResource", "draw": "bar", "importance": "major", "resources": "dated"}]"""),
            mapOf("dated" to """{"name": "Dated", "children": [{"name": "R", "timespan": {"start": "10", "end": "20"}}]}"""),
        )
        assertEquals(true, svg.hasBar("FromResource"))
    }

    @Test
    fun topLevelGroupAlignedToStartLinesUpWithTheFirstTopLevelBar() {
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
    fun topLevelLegacyHistoryKeepsItsPlaceWhenDrawnFromARecursiveTimeline() {
        val legacy = """{"name": "Old", "dynastyGroups": [{"dynasties": [{"name": "OD", "people": [
            {"name": "OP", "importance": "major", "timespan": {"start": "20", "end": "50"}}]}]}]}"""
        val topLevel = fixture.generate(
            fixture.timeline(""""children": [{"name": "Holder", "resources": "old"}]"""),
            mapOf("old" to legacy),
        )
        val inSection = fixture.generate(
            fixture.timeline(""""children": [{"name": "Sec", "draw": "section", "resources": "old"}]"""),
            mapOf("old" to legacy),
        )
        assertEquals(inSection.barY("OP"), topLevel.barY("OP"))
    }
}
