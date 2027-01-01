package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import com.tdn.timeline.ProjectFixture.Companion.assertProblem
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks the problems reported for timespans, dates, durations and approximation values. */
class TimespanChecksTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun timelineCanEndByDurationAndAnEmptyEndIsIgnored() {
        val result = fixture.validate(fixture.timeline(""""children": []""", timespan = """{"start": "1", "duration": "5y", "end": ""}"""))
        assertNoProblem(result, "no readable end")
    }

    @Test
    fun timelineWithoutAReadableEndOrDurationIsReported() {
        val result = fixture.validate(fixture.timeline(""""children": []""", timespan = """{"start": "1", "end": null}"""))
        assertProblem(result, "Proj.json: timespan.end", "the timeline timespan has no readable end")
    }

    @Test
    fun malformedDurationsAndApproximationsAreReported() {
        val result = fixture.validate(
            fixture.timeline(
                """"backgroundEvents": [
                    {"name": "ObjDuration", "timespan": {"start": "2", "duration": {}}},
                    {"name": "EmptyDuration", "timespan": {"start": "2", "duration": ""}},
                    {"name": "ApproxObject", "timespan": {"start": "2", "end": "3", "startApproximate": {}}},
                    {"name": "ApproxNumber", "timespan": {"start": "2", "end": "3", "endApproximate": 4}},
                    {"name": "ApproxText", "timespan": {"start": "2", "end": "3", "startApproximate": "true", "endApproximate": "false"}},
                    {"name": "ApproxNull", "timespan": {"start": "2", "end": "3", "startApproximate": null, "endApproximate": null}},
                    {"name": "EndObject", "timespan": {"start": "2", "end": {}}},
                    {"name": "Reversed", "timespan": {"start": "9", "end": "2"}}
                ]""",
            ),
        )
        assertProblem(result, "backgroundEvents[0].timespan.duration (ObjDuration)", "duration must be a string such as \"5y\"")
        assertProblem(result, "backgroundEvents[1].timespan.duration (EmptyDuration)", "duration \"\" has no unit")
        assertProblem(result, "backgroundEvents[2].timespan.startApproximate (ApproxObject)", """startApproximate must be true, false, a duration such as "25y", "6m", "2w" or "10d", or a date such as "440 BC", "5/1917" or "5/17/1917"""")
        assertProblem(result, "backgroundEvents[3].timespan.endApproximate (ApproxNumber)", """endApproximate must be true, false, a duration such as "25y", "6m", "2w" or "10d", or a date such as "440 BC", "5/1917" or "5/17/1917", not a number (write dates and durations as strings)""")
        assertNoProblem(result, "(ApproxText)")
        assertNoProblem(result, "(ApproxNull)")
        assertProblem(result, "backgroundEvents[6].timespan.end (EndObject)", "end must be a date string")
        assertProblem(result, "WARNING", "backgroundEvents[7].timespan (Reversed)", "the end (2) is before the start (9)")
    }

    @Test
    fun timespansWithoutAnyDatesAreWarningsExceptForPeople() {
        val events = fixture.validate(
            fixture.timeline(
                """"backgroundEvents": [
                    {"name": "NoDates", "timespan": {}},
                    {"name": "EndOnly", "timespan": {"end": "5"}}
                ]""",
            ),
        )
        assertProblem(events, "WARNING", "backgroundEvents[0].timespan (NoDates)", "the timespan has no start, end or duration")
        assertNoProblem(events, "(EndOnly)")

        val people = fixture.validate(
            fixture.timeline(""""channels": [{"name": "C", "resources": "h"}]"""),
            mapOf(
                "h" to """{"dynastyGroups": [{"dynasties": [{"name": "D", "people": [
                    {"name": "OpenEnded", "timespan": {"end": "5"}},
                    {"name": "NoDates", "timespan": {}}
                ]}]}]}""",
            ),
        )
        assertNoProblem(people, "(OpenEnded)")
        // An empty timespan on a person is open-ended, like a missing start, and runs to today.
        assertNoProblem(people, "(NoDates)")
    }

    @Test
    fun lowerCaseBcIsExplainedAndImpossibleDatesAreRejected() {
        val result = fixture.validate(
            fixture.timeline(
                """"backgroundEvents": [
                    {"name": "Lower", "timespan": {"start": "5 bc", "end": "3"}},
                    {"name": "Huge", "timespan": {"start": "99999999999999999999", "end": "3"}},
                    {"name": "Upper", "timespan": {"start": "5 BC", "end": "3 BC"}}
                ]""",
            ),
        )
        assertProblem(result, "(Lower)", "start \"5 bc\" is not a readable date (\"BC\" must be upper case)")
        assertProblem(result, "(Huge)", "is not a readable date")
        assertNoProblem(result, "(Upper)")
    }
}
