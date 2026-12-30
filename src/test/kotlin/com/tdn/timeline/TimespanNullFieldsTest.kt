package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import com.tdn.timeline.ProjectFixture.Companion.messages
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Timespan fields written as null are treated as absent, both when checking and when reading. */
class TimespanNullFieldsTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun nullDatesAndDurationsDoNotStopGeneration() {
        for (span in listOf(
            """{"start": null, "end": "5"}""",
            """{"start": "2", "end": null}""",
            """{"start": "2", "duration": null}""",
            """{"start": null, "end": null, "duration": null}""",
        )) {
            val svg = fixture.generate(
                fixture.timeline(""""backgroundEvents": [{"name": "NullFields", "timespan": $span}]"""),
            )
            assertEquals(span, true, svg.hasBar("NullFields"))
        }
    }

    @Test
    fun nullFieldsInALegacyPersonAreAccepted() {
        val result = fixture.validate(
            fixture.timeline(""""channels": [{"name": "C", "resources": "h"}]"""),
            mapOf("h" to """{"dynastyGroups": [{"dynasties": [{"name": "D", "people": [
                {"name": "P", "timespan": {"start": null, "end": "5"}}]}]}]}"""),
        )
        assertNoProblem(result, "could not be read as")
        assertEquals(messages(result).toString(), emptyList<String>(), result.errors)
    }

    @Test
    fun nullApproximationOnAnUndatedDurationStillMeansDefault() {
        val span = ModelBuilder<Timespan>().fromString(
            Timespan::class.java,
            """{"duration": "5y", "startApproximate": null, "endApproximate": null}""",
        )!!
        assertEquals(Approximation.Default, span.startApproximation)
        assertEquals(Approximation.Default, span.endApproximation)
    }

    @Test
    fun nullFieldsAreReadAsAbsent() {
        val span = ModelBuilder<Timespan>().fromString(
            Timespan::class.java,
            """{"start": null, "end": "5", "duration": null}""",
        )!!
        assertNull(span.start)
        assertNotNull(span.getEnd())
        assertEquals(0L, span.durationDays)
    }
}
