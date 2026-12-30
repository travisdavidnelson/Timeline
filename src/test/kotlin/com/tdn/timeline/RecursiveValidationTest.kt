package com.tdn.timeline

import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.ValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLClassLoader

class RecursiveValidationTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val baseConfig = """
        "config": {
          "defaultPersonStyle": "human", "pixelsPerYear": 10, "heightInPixels": 600,
          "xStart": 50, "yTimelineStart": 20, "majorTickHalfLength": 7, "minorTickHalfLength": 5,
          "tickHalfLength": 6, "dynastyStart": 25, "dynastyBackgroundTitleOffset": 10,
          "dynastyDiff": 25, "lifetimeYDiff": 5, "fateWidth": 5, "channelXOffset": 30, "channelYOffset": 10,
          "approximateYearBackgroundAdjustment": 2, "approximateYearPersonAdjustment": 2,
          "approximateYearTitleAdjustment": 2, "majorTickYears": 10, "minorTickYears": 1,
          "importanceHeights": {"major": 30, "minor": 10},
          "importanceYOffsets": {"major": 20, "minor": 8},
          "importanceXOffsets": {"major": 5, "minor": 2}
        }
    """

    private fun validate(timelineJson: String, resources: Map<String, String> = emptyMap()): ValidationResult {
        val root = folder.newFolder()
        val dir = File(root, "Proj").apply { mkdirs() }
        val cp = File(root, "cp")
        File(cp, "history").mkdirs()
        for ((name, content) in resources) {
            File(cp, "history/$name.json").writeText(content)
        }
        File(dir, "Proj.json").writeText(timelineJson)
        File(dir, "Proj.css").writeText(".human {fill:gold}\n")
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        return URLClassLoader(arrayOf(cp.toURI().toURL()), previous).use { loader ->
            thread.contextClassLoader = loader
            try {
                ProjectValidator(dir, File(dir, "Proj.json")).validate()
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    private fun timeline(body: String): String =
        """{"name": "T", "timespan": {"start": "1", "end": "100"}, $baseConfig, $body}"""

    private fun expectError(result: ValidationResult, vararg parts: String) {
        val errors = result.errors.map { it.format() }
        assertTrue(
            "Expected error containing ${parts.toList()} in $errors",
            errors.any { msg -> parts.all { msg.contains(it) } },
        )
    }

    @Test
    fun rejectsMixedLegacyAndRecursiveKeys() {
        val r1 = validate(timeline(""""channels": [{"name": "C", "resources": "h"}], "children": []"""), mapOf("h" to """{"name": "H", "dynastyGroups": []}"""))
        expectError(r1, "Proj.json", "cannot mix legacy")
        assertNull(r1.project)

        val r2 = validate(
            timeline(""""children": [{"name": "G", "people": []}]"""),
        )
        expectError(r2, "Proj.json: children[0].people (G)", "cannot mix legacy field")

        val r3 = validate(
            timeline(""""channels": [{"name": "C", "resources": "mixed"}]"""),
            mapOf("mixed" to """{"name": "M", "dynastyGroups": [], "children": []}"""),
        )
        expectError(r3, "history/mixed.json", "cannot mix legacy and recursive")

        val r4 = validate(
            timeline(""""channels": [{"name": "C", "resources": "leg"}]"""),
            mapOf("leg" to """{"name": "L", "dynastyGroups": [{"name": "G", "dynasties": [{"name": "D", "draw": "heading", "people": [{"name": "P", "timespan": {"start": "10", "end": "20"}}]}]}]}"""),
        )
        expectError(r4, "history/leg.json: dynastyGroups[0].dynasties[0].draw (D)", "cannot mix recursive field")
    }

    @Test
    fun rejectsUnknownDrawAlignAndBadChildrenType() {
        val r = validate(
            timeline(
                """"children": [
                    {"name": "BadDraw", "draw": "banner"},
                    {"name": "BadAlign", "align": "right"},
                    {"name": "BadKids", "children": "not-a-list"},
                    {"name": "BadChildEl", "children": [42]}
                ]""",
            ),
        )
        expectError(r, "Proj.json: children[0].draw (BadDraw)", "unknown draw")
        expectError(r, "Proj.json: children[1].align (BadAlign)", "unknown align")
        expectError(r, "Proj.json: children[2].children (BadKids)", "children must be a JSON array")
        expectError(r, "Proj.json: children[3].children[0]", "must be a JSON object")
        assertNull(r.project)
    }

    @Test
    fun rejectsConfigAndAuthorOnNonRootItems() {
        val r = validate(
            timeline(""""children": [{"name": "Sub", "config": {}, "author": "Bob", "resources": "sub"}]"""),
            mapOf("sub" to """{"name": "SubFile", "config": {}, "author": "Alice", "children": []}"""),
        )
        expectError(r, "Proj.json: children[0].config (Sub)", "only allowed on the root timeline")
        expectError(r, "Proj.json: children[0].author (Sub)", "only allowed on the root timeline")
        expectError(r, "history/sub.json: config (SubFile)", "only allowed on the root timeline")
        expectError(r, "history/sub.json: author (SubFile)", "only allowed on the root timeline")
    }

    @Test
    fun detectsDirectAndIndirectResourceCyclesWithChain() {
        val direct = validate(
            timeline(""""children": [{"name": "Loop", "resources": "self"}]"""),
            mapOf("self" to """{"name": "Self", "resources": "self", "children": []}"""),
        )
        expectError(direct, "history/self.json: resources (Self)", "circular resource reference: self -> self")

        val indirect = validate(
            timeline(""""children": [{"name": "Start", "resources": "a"}]"""),
            mapOf(
                "a" to """{"name": "A", "children": [{"name": "ToB", "resources": "b"}]}""",
                "b" to """{"name": "B", "children": [{"name": "ToC", "resources": "c"}]}""",
                "c" to """{"name": "C", "children": [{"name": "BackToA", "resources": "a"}]}""",
            ),
        )
        expectError(indirect, "history/c.json: children[0].resources (BackToA)", "circular resource reference: a -> b -> c -> a")
    }

    @Test
    fun allowsSameResourceInSeparateNonCyclicBranches() {
        val r = validate(
            timeline(""""children": [{"name": "Branch1", "resources": "shared"}, {"name": "Branch2", "resources": "shared"}]"""),
            mapOf("shared" to """{"name": "Shared", "children": [{"name": "Item", "timespan": {"start": "10", "end": "20"}}]}"""),
        )
        assertEquals(emptyList<String>(), r.errors.map { it.format() })
        assertNotNull(r.project)
        assertEquals(2, r.project!!.timeline.children.size)
    }

    @Test
    fun reportsMissingAndInvalidResources() {
        val r = validate(
            timeline(
                """"children": [
                    {"name": "Missing", "resources": "nope"},
                    {"name": "Blank", "resources": "   "},
                    {"name": "NotStr", "resources": 123}
                ]""",
            ),
        )
        expectError(r, "history/nope.json", "missing")
        expectError(r, "Proj.json: children[1].resources (Blank)", "names no history files")
        expectError(r, "Proj.json: children[2].resources (NotStr)", "comma-separated string")
    }

    @Test
    fun enforcesDepthAndExpandedItemLimits() {
        // 35 levels deep inline
        var nested = """{"name": "Leaf", "timespan": {"start": "10", "end": "20"}}"""
        for (i in 34 downTo 1) {
            nested = """{"name": "L$i", "children": [$nested]}"""
        }
        val deepResult = validate(timeline(""""children": [$nested]"""))
        expectError(deepResult, "Proj.json:", "exceeds the maximum depth of 32")

        // DAG that expands to 2^18 > 100,000 items without exceeding depth 32
        val resources = LinkedHashMap<String, String>()
        resources["n0"] = """{"name": "Leaf", "children": [{"name": "B", "timespan": {"start": "10", "end": "20"}}]}"""
        for (i in 1..18) {
            resources["n$i"] = """{"name": "N$i", "resources": "n${i - 1},n${i - 1}", "children": []}"""
        }
        val hugeResult = validate(timeline(""""children": [{"name": "Root", "resources": "n18"}]"""), resources)
        expectError(hugeResult, "exceeds the maximum of 100000 items")
    }

    @Test
    fun checksBarDatesOverlayPlacementFateAndDeepApproximations() {
        val r = validate(
            timeline(
                """"children": [
                    {"name": "NoDateBar", "draw": "bar"},
                    {"name": "LooseOverlay", "draw": "overlay", "timespan": {"start": "10", "end": "20"}},
                    {"name": "FateHeading", "fate": "oops"},
                    {"name": "Deep", "children": [
                        {"name": "Deeper", "children": [
                            {"name": "BadApprox", "importance": "unconfigured", "timespan": {"start": "10", "end": "20", "startApproximate": "5 yrs"},
                             "children": [{"name": "NoDateOverlay"}]}
                        ]}
                    ]}
                ],
                "backgroundEvents": [
                    {"name": "WrongDrawBg", "draw": "bar", "timespan": {"start": "10", "end": "20"}}
                ]""",
            ),
        )
        expectError(r, "Proj.json: children[0] (NoDateBar)", "bar has no timespan")
        expectError(r, "Proj.json: children[1] (LooseOverlay)", "overlay can only appear inside a bar")
        expectError(r, "Proj.json: children[2].fate (FateHeading)", "fate is only allowed on a bar")
        expectError(r, "Proj.json: children[3].children[0].children[0].timespan.startApproximate (BadApprox)", "unknown unit")
        expectError(r, "Proj.json: children[3].children[0].children[0].children[0] (NoDateOverlay)", "overlay has no timespan")
        expectError(r, "Proj.json: config", "importance \"unconfigured\" is not configured")
        expectError(r, "Proj.json: backgroundEvents[0].draw (WrongDrawBg)", "must have draw \"background\"")
    }

    @Test
    fun allowsBarWithDatesInferredFromChildren() {
        val r = validate(
            timeline(
                """"children": [
                    {"name": "InferredBar", "draw": "bar", "importance": "major", "children": [
                        {"name": "Phase", "style": "phase", "timespan": {"start": "20", "end": "40", "startApproximate": "5y"}}
                    ]}
                ]""",
            ),
        )
        assertEquals(emptyList<String>(), r.errors.map { it.format() })
        assertNotNull(r.project)
    }
}
