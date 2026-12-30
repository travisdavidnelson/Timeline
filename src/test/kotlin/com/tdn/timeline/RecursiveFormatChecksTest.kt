package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertNoProblem
import com.tdn.timeline.ProjectFixture.Companion.assertProblem
import com.tdn.timeline.ProjectFixture.Companion.messages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Checks the problems reported for recursive-format items, roles, backgrounds and resources. */
class RecursiveFormatChecksTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun eachRoleReportsTheFieldsItRequires() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "S", "draw": "section", "fate": "died", "timespan": {"start": "2", "end": "9"}, "children": [
                      {"draw": "heading", "headerStart": "soon"},
                      {"name": "G", "draw": "group", "timespan": {"start": "5", "end": "9"}},
                      {"name": "NoDates", "draw": "bar"},
                      {"name": "LooseOverlay", "draw": "overlay"},
                      {"name": "LooseOverlayDated", "draw": "overlay", "timespan": {"start": "3", "end": "4"}},
                      {"draw": "background", "timespan": {"start": "3", "end": "4"}},
                      {"name": "BgNoDates", "draw": "background"},
                      {"name": "BgDated", "draw": "background", "timespan": {"start": "3", "end": "4"}},
                      {"name": "H", "draw": "heading", "timespan": "bad", "children": "no"},
                      "not an item"
                    ]}
                ]""",
            ),
        )
        assertProblem(result, "Proj.json: children[0].fate (S)", "fate is only allowed on a bar, not on a section")
        assertProblem(result, "Proj.json: children[0].children[0].name", "name is missing")
        assertProblem(result, "Proj.json: children[0].children[0].headerStart", "headerStart \"soon\" is not a readable date")
        assertProblem(result, "Proj.json: children[0].children[2] (NoDates)", "bar has no timespan and no children with dates to infer one from")
        assertProblem(result, "Proj.json: children[0].children[3] (LooseOverlay)", "overlay has no timespan")
        assertProblem(result, "Proj.json: children[0].children[3] (LooseOverlay)", "overlay can only appear inside a bar or another overlay")
        assertProblem(result, "Proj.json: children[0].children[4] (LooseOverlayDated)", "overlay can only appear inside a bar or another overlay")
        assertProblem(result, "Proj.json: children[0].children[5].name", "name is missing")
        assertProblem(result, "Proj.json: children[0].children[6] (BgNoDates)", "background event has no timespan")
        assertProblem(result, "Proj.json: children[0].children[8].timespan (H)", "the timespan must be a JSON object")
        assertProblem(result, "Proj.json: children[0].children[8].children (H)", "children must be a JSON array")
        assertProblem(result, "Proj.json: children[0].children[9]", "a timeline item must be a JSON object")
        assertNull(result.project)
    }

    @Test
    fun backgroundEventsListRejectsWrongShapesAndRoles() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "H", "backgroundEvents": [
                      "bad",
                      {"name": "WrongDraw", "draw": "bar", "timespan": {"start": "1", "end": "2"}, "fate": "x", "config": {}},
                      {"draw": "background"},
                      {"name": "NoSpan", "draw": "background", "timespan": null},
                      {"name": "Ok", "draw": "background", "timespan": {"start": "2", "end": "3"}}
                    ], "children": [{"name": "P", "timespan": {"start": "2", "end": "3"}}]},
                    {"name": "NotAList", "backgroundEvents": 5}
                ]""",
            ),
        )
        assertProblem(result, "Proj.json: children[0].backgroundEvents[0]", "an event must be a JSON object")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[1].draw (WrongDraw)", "items in backgroundEvents must have draw \"background\" or omit draw, not \"bar\"")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[1].fate (WrongDraw)", "fate is only allowed on a bar, not on a background")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[1].config (WrongDraw)", "config is only allowed on the root timeline")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[2].name", "name is missing")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[2]", "the event has no timespan")
        assertProblem(result, "Proj.json: children[0].backgroundEvents[3]", "the event has no timespan")
        assertNoProblem(result, "backgroundEvents[4]")
        assertProblem(result, "Proj.json: children[1].backgroundEvents (NotAList)", "backgroundEvents must be a JSON array")
    }

    @Test
    fun nullFieldsAreTreatedAsAbsent() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "NullDraw", "draw": null, "align": null, "timespan": {"start": "2", "end": "3"}},
                    {"name": "NullKids", "children": null, "resources": null, "backgroundEvents": null}
                ], "backgroundEvents": null""",
            ),
        )
        assertEquals(messages(result).toString(), emptyList<String>(), result.errors)
        assertNotNull(result.project)
    }

    @Test
    fun drawAndAlignMustBeKnownStrings() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "NumberDraw", "draw": 5},
                    {"name": "NumberAlign", "align": 5},
                    {"name": "UnknownAlign", "align": "end"},
                    {"name": "StartAlign", "align": "start", "timespan": {"start": "2", "end": "3"}}
                ]""",
            ),
        )
        assertProblem(result, "Proj.json: children[0].draw (NumberDraw)", "draw must be one of section, heading, bar, overlay, background or group")
        assertProblem(result, "Proj.json: children[1].align (NumberAlign)", "align must be \"start\"")
        assertProblem(result, "Proj.json: children[2].align (UnknownAlign)", "unknown align \"end\" (use \"start\")")
        assertNoProblem(result, "StartAlign")
    }

    @Test
    fun resourcesMustBeAListOfNames() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "Res", "resources": 4},
                    {"name": "BlankRes", "resources": "  "},
                    {"name": "EmptyRes", "resources": "dated,,other"},
                    {"name": "RootRes", "resources": "dated"}
                ]""",
            ),
            mapOf(
                "dated" to """{"name": "Dated", "children": [{"name": "R", "timespan": {"start": "10", "end": "20"}}]}""",
                "other" to """{"name": "Other", "children": []}""",
            ),
        )
        assertProblem(result, "Proj.json: children[0].resources (Res)", "resources must be a comma-separated string")
        assertProblem(result, "Proj.json: children[1].resources (BlankRes)", "resources names no history files")
        assertProblem(result, "Proj.json: children[2].resources (EmptyRes)", "resources contains an empty resource name")
        assertNoProblem(result, "history/dated.json")
    }

    @Test
    fun barsCanInferTheirDatesFromDescendantsAndResources() {
        val nested = fixture.validate(
            fixture.timeline(
                """"children": [{"name": "Inferred", "draw": "bar", "children": [
                    "skip",
                    {"name": "Inner", "children": [{"name": "Deep", "timespan": {"start": "4", "end": "8"}}]}
                ]}]""",
            ),
        )
        assertNoProblem(nested, "no children with dates")

        val resourceRoot = fixture.validate(
            fixture.timeline(""""children": [{"name": "RootDated", "draw": "bar", "resources": "rootdated, missing"}]"""),
            mapOf("rootdated" to """{"name": "RD", "timespan": {"start": "1", "end": "5"}, "children": []}"""),
        )
        assertNoProblem(resourceRoot, "no children with dates")

        val nestedResource = fixture.validate(
            fixture.timeline(""""children": [{"name": "ViaNested", "draw": "bar", "resources": "outer, , outer"}]"""),
            mapOf(
                "outer" to """{"name": "Outer", "resources": "inner, outer", "children": []}""",
                "inner" to """{"name": "Inner", "children": [{"name": "D", "timespan": {"start": "2", "end": "6"}}]}""",
            ),
        )
        assertNoProblem(nestedResource, "no children with dates")
        assertProblem(nestedResource, "circular resource reference: outer -> outer")
    }

    @Test
    fun historyRootWithItsOwnDrawIsCheckedAsThatRole() {
        val result = fixture.validate(
            fixture.timeline(""""children": [{"name": "S", "draw": "section", "resources": "bar-root, heading-root"}]"""),
            mapOf(
                "bar-root" to """{"name": "BarRoot", "draw": "bar", "headerStart": "4", "children": [{"name": "T", "timespan": {"start": "2", "end": "3"}}]}""",
                "heading-root" to """{"draw": "heading", "children": []}""",
            ),
        )
        assertProblem(result, "history/heading-root.json: name", "name is missing")
        assertNoProblem(result, "BarRoot")
    }

    @Test
    fun sharedHistoryReportsItsOwnErrorsOnceButIsFollowedOnEveryPath() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [
                    {"name": "A", "draw": "section", "resources": "hist"},
                    {"name": "B", "draw": "section", "resources": "hist"}
                ]""",
            ),
            mapOf("hist" to """{"name": "Hist", "draw": 7, "children": "no", "align": "start"}"""),
        )
        val all = messages(result)
        assertEquals(all.toString(), 1, all.count { it.contains("draw must be one of") })
        assertEquals(all.toString(), 1, all.count { it.contains("children must be a JSON array") })
    }

    @Test
    fun unknownFieldsInRecursiveItemsAreWarningsUnlessTheyHoldContent() {
        val result = fixture.validate(
            fixture.timeline(
                """"children": [{
                    "name": "S", "draw": "section",
                    "odd": [{"people": []}],
                    "list": [1, 2],
                    "nested": {"inner": {"dynasties": []}},
                    "plain": {"a": 1},
                    "config": null,
                    "author": null
                }]""",
            ),
        )
        assertProblem(result, "ERROR", "unknown field \"odd\" holds")
        assertProblem(result, "ERROR", "unknown field \"nested\" holds")
        assertProblem(result, "WARNING", "unknown field \"list\" is ignored")
        assertProblem(result, "WARNING", "unknown field \"plain\" is ignored")
        assertNoProblem(result, "only allowed on the root timeline")
    }
}
