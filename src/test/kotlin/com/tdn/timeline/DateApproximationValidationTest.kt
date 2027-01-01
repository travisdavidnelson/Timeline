package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DateApproximationValidationTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private fun errors(span: String): List<String> =
        fixture.validate(fixture.timeline(""""children": [{"name": "Group", "backgroundEvents": [
            {"name": "Event", "timespan": ${span}}]}]""")).errors.map { it.format() }

    @Test
    fun missingDatesAreReportedForDateApproximationsButNotForDurations() {
        assertEquals(emptyList<String>(), errors("""{"startApproximate": "5y", "endApproximate": "10d"}"""))
        for (span in listOf(
            """{"startApproximate": "5"}""",
            """{"start": null, "startApproximate": "5"}""",
        )) {
            val found = errors(span)
            assertEquals(found.toString(), 1, found.size)
            assertTrue(found[0], found[0].contains("""Event): startApproximate "5" needs the corresponding start date"""))
        }
        for (span in listOf(
            """{"start": "5", "endApproximate": "10"}""",
            """{"start": "5", "end": "", "endApproximate": "10"}""",
            """{"start": "5", "end": null, "endApproximate": "10"}""",
            """{"duration": "5d", "endApproximate": "10"}""",
            """{"start": "5", "duration": "0d", "endApproximate": "10"}""",
        )) {
            val found = errors(span)
            assertEquals(span + " " + found, 1, found.size)
            assertTrue(found[0], found[0].contains("""Event): endApproximate "10" needs the corresponding end date"""))
        }
        assertEquals(
            emptyList<String>(),
            errors("""{"start": "1/1/5", "duration": "5d", "endApproximate": "1/10/5"}"""),
        )
    }

    @Test
    fun unreadableDatesAreNotReportedTwice() {
        val cases = listOf(
            """{"start": "bad", "end": "20", "startApproximate": "5"}""",
            """{"start": "10", "end": "bad", "endApproximate": "30"}""",
            """{"start": "bad", "duration": "5d", "endApproximate": "30"}""",
            """{"start": {}, "duration": "5d", "endApproximate": "30"}""",
            """{"start": "10", "duration": {}, "endApproximate": "30"}""",
        )
        for (span in cases) {
            val found = errors(span)
            assertEquals(span + " " + found, 1, found.size)
            assertTrue(found[0], !found[0].contains("Approximate"))
        }
        val both = errors("""{"start": "bad", "end": "20", "startApproximate": "unknown"}""")
        assertEquals(both.toString(), 2, both.size)
        assertTrue(both.toString(), both.any { it.contains("accepted values are") })
    }

    @Test
    fun anEndThatCannotBeDerivedIsReported() {
        val found = errors("""{"start": "10", "duration": "9223372036854775807d", "endApproximate": "30"}""")
        assertEquals(found.toString(), 1, found.size)
        assertTrue(found[0], found[0].contains("""Event): endApproximate "30" cannot use the end derived from this timespan's start and duration"""))
    }

    @Test
    fun invalidValuesDescribeEveryAcceptedForm() {
        for (value in listOf(""""unknown"""", "[]", "1917", "{}", """"440 bc"""")) {
            val found = errors("""{"start": "10", "end": "20", "endApproximate": ${value}}""")
            assertEquals(value + " " + found, 1, found.size)
            assertTrue(found[0], found[0].startsWith("ERROR Proj.json: children[0].backgroundEvents[0].timespan.endApproximate (Event): "))
            assertTrue(found[0], found[0].contains(ApproximationValues.ACCEPTED))
        }
    }

    @Test
    fun configuredDefaultRemainsADuration() {
        val result = fixture.validate(
            fixture.timeline(""""children": []""", extraConfig = """"approximateDuration": "1917""""),
        )
        assertEquals(1, result.errors.size)
        assertTrue(result.errors[0].format().contains("approximateDuration"))
    }
}
