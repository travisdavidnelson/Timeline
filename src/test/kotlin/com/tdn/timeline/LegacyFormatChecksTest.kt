package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import com.tdn.timeline.ProjectFixture.Companion.assertProblem
import com.tdn.timeline.ProjectFixture.Companion.messages
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks the problems reported for legacy-format channels, histories, groups, dynasties and people. */
class LegacyFormatChecksTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    private fun withHistory(history: String) =
        fixture.validate(fixture.timeline(""""channels": [{"name": "C", "resources": "h"}], "backgroundEvents": null"""), mapOf("h" to history))

    @Test
    fun channelsMustBeObjectsThatNameTheirResources() {
        val result = fixture.validate(
            fixture.timeline(
                """"channels": [
                    5,
                    {"name": "List", "resources": ["x"]},
                    {"name": "Blank", "resources": "  "},
                    {"name": "Null", "resources": null},
                    {"resources": "h"}
                ]""",
            ),
            mapOf("h" to """{"name": "H", "dynastyGroups": []}"""),
        )
        assertProblem(result, "Proj.json: channels[0]", "a channel must be a JSON object")
        assertProblem(result, "Proj.json: channels[1].resources (List)", "resources must be a comma-separated string")
        assertProblem(result, "Proj.json: channels[2].resources (Blank)", "the channel names no history resources")
        assertProblem(result, "Proj.json: channels[3].resources (Null)", "the channel names no history resources")
        assertProblem(result, "Proj.json: channels[4].name", "name is missing")
    }

    @Test
    fun nullChannelsAreTreatedAsAbsent() {
        val result = fixture.validate(fixture.timeline(""""channels": null"""))
        assertEquals(messages(result).toString(), emptyList<String>(), result.errors)
    }

    @Test
    fun malformedGroupsAndDynastiesAreReportedWithTheirPaths() {
        val result = withHistory(
            """{"name": "H", "timespan": {"start": "1"}, "dynastyGroups": [
                3,
                {"name": "Empty", "dynasties": []},
                {"name": "NullDynasties", "dynasties": null},
                {"name": "Bad", "dynasties": 4},
                {"name": "G", "dynasties": [
                  2,
                  {"name": "NoPeople", "people": []},
                  {"name": "NullPeople", "people": null},
                  {"name": "BadPeople", "people": "x", "headerStart": null},
                  {"name": "D", "headerStart": "4", "backgroundEvents": null, "people": [
                    {"name": "Open", "titles": [{"name": "t", "timespan": {"start": "2", "end": "3"}}]}
                  ]}
                ]}
            ]}""",
        )
        assertProblem(result, "history/h.json: dynastyGroups[0]", "a dynasty group must be a JSON object")
        assertProblem(result, "WARNING history/h.json: dynastyGroups[1] (Empty)", "the dynasty group has no dynasties")
        assertProblem(result, "WARNING history/h.json: dynastyGroups[2] (NullDynasties)", "the dynasty group has no dynasties")
        assertProblem(result, "history/h.json: dynastyGroups[3].dynasties (Bad)", "dynasties must be a JSON array")
        assertProblem(result, "history/h.json: dynastyGroups[4].dynasties[0]", "a dynasty must be a JSON object")
        assertProblem(result, "history/h.json: dynastyGroups[4].dynasties[1] (NoPeople)", "the dynasty has no people")
        assertProblem(result, "history/h.json: dynastyGroups[4].dynasties[2] (NullPeople)", "the dynasty has no people")
        assertProblem(result, "history/h.json: dynastyGroups[4].dynasties[3].people (BadPeople)", "people must be a JSON array")
        assertNoProblem(result, "(Open)")
        assertNoProblem(result, "headerStart")
    }

    @Test
    fun peopleWithoutDatesNeedTitlesOrEventsToInferThem() {
        val result = withHistory(
            """{"name": "H", "dynastyGroups": [{"name": "G", "dynasties": [{"name": "D", "people": [
                1,
                {"name": "Nothing"},
                {"name": "NullSpan", "timespan": null, "foregroundEvents": [{"name": "e", "timespan": {"start": "2", "end": "3"}}]},
                {"name": "EmptyTitles", "titles": [], "foregroundEvents": []},
                {"name": "BadTitles", "timespan": {"start": "2", "end": "3"}, "titles": 4},
                {"name": "NullEvents", "timespan": {"start": "2", "end": "3"}, "foregroundEvents": null}
            ]}]}]}""",
        )
        assertProblem(result, "history/h.json: dynastyGroups[0].dynasties[0].people[0]", "a person must be a JSON object")
        assertProblem(result, "history/h.json: dynastyGroups[0].dynasties[0].people[1] (Nothing)", "the person has no timespan and no titles or events to infer one from")
        assertProblem(result, "history/h.json: dynastyGroups[0].dynasties[0].people[3] (EmptyTitles)", "the person has no timespan and no titles or events to infer one from")
        // The message is on the titles list itself, so it does not name the person.
        assertProblem(result, "history/h.json: dynastyGroups[0].dynasties[0].people[4].titles: titles must be a JSON array")
        assertNoProblem(result, "(NullSpan)")
        assertNoProblem(result, "(NullEvents)")
    }

    @Test
    fun eventsNeedATimespanAndBackgroundEventsNeedAName() {
        val result = fixture.validate(
            fixture.timeline(
                """"channels": [{"name": "C", "resources": "h"}],
                   "backgroundEvents": [
                     {"timespan": {"start": "2", "end": "3"}},
                     {"name": "NoSpan"},
                     {"name": "NullSpan", "timespan": null},
                     "text"
                   ]""",
            ),
            mapOf("h" to """{"name": "H", "backgroundEvents": "none", "dynastyGroups": null}"""),
        )
        assertProblem(result, "Proj.json: backgroundEvents[0].name", "name is missing")
        assertProblem(result, "Proj.json: backgroundEvents[1] (NoSpan)", "the event has no timespan")
        assertProblem(result, "Proj.json: backgroundEvents[2] (NullSpan)", "the event has no timespan")
        assertProblem(result, "Proj.json: backgroundEvents[3]", "an event must be a JSON object")
        assertProblem(result, "history/h.json: backgroundEvents", "backgroundEvents must be a JSON array")
    }
}
