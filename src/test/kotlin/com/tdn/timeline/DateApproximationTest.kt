package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DateApproximationTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private enum class Format { LEGACY, RECURSIVE }

    private data class Project(val json: String, val history: Map<String, String>)

    private fun project(format: Format, span: String): Project {
        val timelineRange = """{"start": "500 BC", "end": "100"}"""
        val band = """"backgroundEvents": [{"name": "Band", "style": "era", "timespan": ${span}}]"""
        val base = """"name": "Athens", "importance": "major", "style": "human", "timespan": ${span}"""
        return when (format) {
            Format.LEGACY -> Project(
                fixture.timeline(""""channels": [{"name": "C", "resources": "h"}]""", timelineRange),
                mapOf("h" to """{"name": "H", "dynastyGroups": [{"name": "G", "dynasties": [{"name": "D",
                    "people": [{${base}, "titles": [{"name": "reign", "timespan": ${span}}]}], ${band}}]}]}"""),
            )
            Format.RECURSIVE -> Project(
                fixture.timeline(""""resources": "h"""", timelineRange),
                mapOf("h" to """{"name": "H", "children": [{"name": "Group", "children": [
                    {${base}, "children": [{"name": "Title", "style": "reign", "draw": "overlay", "timespan": ${span}}]}],
                    ${band}}]}"""),
            )
        }
    }

    private fun svg(project: Project): String = fixture.generate(project.json, project.history).text

    private fun assertEquivalent(dates: String, durationValues: String, dateValues: String) {
        for (format in Format.entries) {
            val byDuration = svg(project(format, "{${dates}, ${durationValues}}"))
            val byDate = svg(project(format, "{${dates}, ${dateValues}}"))
            val exact = svg(project(format, "{${dates}}"))
            assertTrue("${format}: expected fades", byDate.contains("approxFade"))
            assertNotEquals(format.toString(), exact, byDate)
            assertEquals("${format}: ${dates}, ${dateValues}", byDuration, byDate)
        }
    }

    @Test
    fun yearDatesAndYearDurationsDrawIdenticalSvgInBothFormats() {
        assertEquivalent(
            """"start": "430 BC", "end": "420 BC"""",
            """"startApproximate": "10y", "endApproximate": "5y"""",
            """"startApproximate": "440 BC", "endApproximate": "415 BC"""",
        )
        assertEquivalent(
            """"start": "1", "end": "1"""",
            """"startApproximate": "1y", "endApproximate": "2y"""",
            """"startApproximate": "1 BC", "endApproximate": "3"""",
        )
        assertEquivalent(
            """"start": "3 BC", "end": "1 BC"""",
            """"startApproximate": "2y", "endApproximate": "3y"""",
            """"startApproximate": "5 BC", "endApproximate": "3"""",
        )
    }

    @Test
    fun specificDaysAndDayDurationsDrawIdenticalSvgInBothFormats() {
        assertEquivalent(
            """"start": "12/31/1 BC", "end": "1/10/1"""",
            """"startApproximate": "2w", "endApproximate": "10d"""",
            """"startApproximate": "12/17/1 BC", "endApproximate": "1/20/1"""",
        )
        assertEquivalent(
            """"start": "1/1/50", "duration": "100d"""",
            """"startApproximate": "true", "endApproximate": "10d"""",
            """"startApproximate": "true", "endApproximate": "4/21/50"""",
        )
    }

    @Test
    fun wrongSideAndEqualDatesNameTheItemFileFieldAndBothDates() {
        val cases = listOf(
            Triple("startApproximate", "430 BC", """startApproximate "430 BC" must be earlier than start "430 BC""""),
            Triple("startApproximate", "425 BC", """startApproximate "425 BC" must be earlier than start "430 BC""""),
            Triple("endApproximate", "420 BC", """endApproximate "420 BC" must be later than end "420 BC""""),
            Triple("endApproximate", "425 BC", """endApproximate "425 BC" must be later than end "420 BC""""),
        )
        for (format in Format.entries) {
            for ((field, value, message) in cases) {
                val p = project(format, """{"start": "430 BC", "end": "420 BC", "${field}": "${value}"}""")
                val result = fixture.validate(p.json, p.history)
                val errors = result.errors.map { it.format() }
                assertEquals(errors.toString(), 3, errors.size)
                for (item in listOf("Athens", "Band", if (format == Format.LEGACY) "reign" else "Title")) {
                    assertTrue(errors.toString(), errors.any {
                        it.startsWith("ERROR history/h.json: ") &&
                            it.contains("timespan.${field} (${item})") && it.endsWith(message)
                    })
                }
                assertNull(result.project)
            }
        }
    }

    private fun check(p: Project): Pair<Int, CapturedOutput> {
        val project = fixture.project(p.json, p.history)
        var code = -1
        val output = captureOutput {
            code = TimelineCommand.run(arrayOf("--check", project.dir.parent))
        }
        assertFalse("Checking must not write output", File(project.dir, "output").exists())
        return code to output
    }

    @Test
    fun checkCommandSucceedsForValidDatesAndFailsForInvalidDates() {
        for (format in Format.entries) {
            val valid = check(project(format, """{"start": "430 BC", "end": "420 BC", "startApproximate": "440 BC", "endApproximate": "410 BC"}"""))
            assertEquals(valid.second.out + valid.second.err, 0, valid.first)

            val invalid = listOf(
                """"startApproximate": "429 BC"""" to """startApproximate "429 BC" must be earlier than start "430 BC"""",
                """"endApproximate": "421 BC"""" to """endApproximate "421 BC" must be later than end "420 BC"""",
                """"startApproximate": "someday"""" to "accepted values are " + ApproximationValues.ACCEPTED,
            )
            for ((approximation, message) in invalid) {
                val p = project(format, """{"start": "430 BC", "end": "420 BC", ${approximation}}""")
                val (code, output) = check(p)
                assertEquals(output.out + output.err, 1, code)
                assertTrue(
                    output.err,
                    output.err.contains("ERROR history/h.json:") && output.err.contains("(Athens)") && output.err.contains(message),
                )
            }
        }
    }

    @Test
    fun unusedHistoryFilesAreAlsoChecked() {
        val project = fixture.project(
            fixture.timeline(""""children": []"""),
            mapOf("unused" to """{"name": "H", "children": [{"name": "Unused", "timespan": {"start": "10", "end": "20", "startApproximate": "15"}}]}"""),
        )
        var code = -1
        val output = captureOutput { code = TimelineCommand.run(arrayOf("--check", project.dir.parent)) }
        assertEquals(output.out + output.err, 1, code)
        assertTrue(output.err, output.err.contains("history/unused.json") && output.err.contains("(Unused)"))
    }
}
