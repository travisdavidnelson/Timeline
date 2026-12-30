package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import com.tdn.timeline.ProjectFixture.Companion.assertProblem
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks the problems reported for the timeline config and its importance settings. */
class ConfigChecksTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private fun people(count: Int, importance: String = "rare", named: Boolean = true): String =
        (1..count).joinToString(",") { i ->
            val name = if (named) """"name": "P$i", """ else ""
            """{$name"importance": "$importance", "timespan": {"start": "2", "end": "3"}}"""
        }

    private fun legacyWith(people: String) = fixture.validate(
        fixture.timeline(""""channels": [{"name": "C", "resources": "h"}]"""),
        mapOf("h" to """{"dynastyGroups": [{"dynasties": [{"name": "D", "people": [$people]}]}]}"""),
    )

    @Test
    fun importanceUsedBySeveralPeopleIsReportedOnceWithThreeExamples() {
        val result = legacyWith(people(4))
        assertProblem(result, "Proj.json: config", "importance \"rare\" is not configured", "4 people use it", "P1 (history/h.json), P2 (history/h.json), P3 (history/h.json), ...")
    }

    @Test
    fun unnamedPeopleAreListedAsUnnamed() {
        val result = legacyWith(people(1, named = false))
        assertProblem(result, "importance \"rare\" is not configured", "1 person uses it, for example unnamed (history/h.json)")
    }

    @Test
    fun importanceMissingFromTwoSettingsNamesBoth() {
        val json = fixture.timeline(""""children": [{"name": "P", "importance": "rare", "timespan": {"start": "2", "end": "3"}}]""")
            .replace(""""importanceYOffsets": {"major": 20, "semimajor": 15, "minor": 8}""", """"importanceYOffsets": {"major": 20, "semimajor": 15, "minor": 8, "rare": 4}""")
        val result = fixture.validate(json)
        assertProblem(result, "importance \"rare\" is not configured: config.importanceHeights and config.importanceXOffsets have no entry for it")
        assertNoProblem(result, "importanceYOffsets have")
    }

    @Test
    fun missingAndMalformedImportanceMapsAreReported() {
        val noMaps = fixture.validate("""{"name": "T", "timespan": {"start": "1", "end": "9"}, "config": {"pixelsPerYear": 2}}""")
        assertProblem(noMaps, "Proj.json: config.importanceHeights", "the config has no importanceHeights")
        assertProblem(noMaps, "Proj.json: config.importanceXOffsets", "the config has no importanceXOffsets")

        val badMap = fixture.validate(
            """{"name": "T", "timespan": {"start": "1", "end": "9"}, "config": {"importanceHeights": 3, "importanceYOffsets": null, "importanceXOffsets": {}}}""",
        )
        assertProblem(badMap, "Proj.json: config.importanceHeights", "importanceHeights must be a JSON object")
        assertProblem(badMap, "Proj.json: config.importanceYOffsets", "the config has no importanceYOffsets")
    }

    @Test
    fun defaultApproximationMustBeADurationString() {
        val number = fixture.validate("""{"name": "T", "timespan": {"start": "1", "end": "9"}, "config": {"approximateDuration": 5}}""")
        assertProblem(number, "Proj.json: config.approximateDuration", "approximateDuration must be a duration string such as \"25y\"")

        val bad = fixture.validate("""{"name": "T", "timespan": {"start": "1", "end": "9"}, "config": {"approximateDuration": "soon"}}""")
        assertProblem(bad, "Proj.json: config.approximateDuration", "approximateDuration \"soon\" is not a duration such as \"25y\"")

        val absent = fixture.validate(
            """{"name": "T", "timespan": {"start": "1", "end": "9"}, "config": {"approximateDuration": null, "importanceHeights": {}, "importanceYOffsets": {}, "importanceXOffsets": {}}}""",
        )
        assertNoProblem(absent, "approximateDuration")
    }
}
