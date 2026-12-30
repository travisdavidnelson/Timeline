package com.tdn.timeline

import com.tdn.timeline.ProjectFixture.Companion.assertProblem
import com.tdn.timeline.ProjectFixture.Companion.messages
import com.tdn.timeline.validation.ProjectValidator
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Checks how history files named by resources are loaded, shared and followed. */
class ResourceLoaderTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture = ProjectFixture(folder)

    @Test
    fun historyFileThatIsNotAnObjectIsReportedOnce() {
        val result = fixture.validate(
            fixture.timeline(""""channels": [{"name": "C", "resources": "arr, arr"}]"""),
            mapOf("arr" to "[]"),
        )
        assertProblem(result, "history/arr.json", "the history file must contain a JSON object")
        assertEquals(messages(result).toString(), 1, messages(result).count { it.contains("must contain a JSON object") })
    }

    @Test
    fun historyFileWithInvalidJsonIsReported() {
        val result = fixture.validate(
            fixture.timeline(""""children": [{"name": "S", "draw": "section", "resources": "broken"}]"""),
            mapOf("broken" to "{not json"),
        )
        assertProblem(result, "history/broken.json", "the file is not valid JSON")
    }

    @Test
    fun chainOfResourcesDeeperThanTheLimitIsRejected() {
        val depth = ProjectValidator.MAX_DEPTH + 2
        val files = (0 until depth).associate { i ->
            "r$i" to if (i == depth - 1) {
                """{"name": "Leaf", "children": [{"name": "P", "timespan": {"start": "2", "end": "3"}}]}"""
            } else {
                """{"name": "R$i", "resources": "r${i + 1}", "children": []}"""
            }
        }
        val result = fixture.validate(fixture.timeline(""""children": [{"name": "Top", "resources": "r0"}]"""), files)
        assertProblem(result, "nesting exceeds the maximum depth of " + ProjectValidator.MAX_DEPTH)
    }

    @Test
    fun mixedHistoryIsReportedOnceWhenTwoItemsUseIt() {
        val result = fixture.validate(
            fixture.timeline(""""children": [{"name": "A", "resources": "mixed"}, {"name": "B", "resources": "mixed"}]"""),
            mapOf("mixed" to """{"name": "M", "dynastyGroups": [], "draw": "group"}"""),
        )
        assertProblem(result, "history/mixed.json (M)", "cannot mix legacy and recursive fields (draw)")
        assertEquals(messages(result).toString(), 1, messages(result).count { it.contains("cannot mix legacy and recursive") })
    }

    @Test
    fun timelineFileThatIsAFolderIsReportedAsMissing() {
        val project = fixture.project("{}")
        val json = File(project.dir, "Proj.json")
        json.delete()
        json.mkdirs()
        val result = ProjectValidator(project.dir, json).validate()
        assertProblem(result, "the timeline file does not exist")
    }

    @Test
    fun cssFileThatIsAFolderIsReportedAsMissing() {
        val project = fixture.project(fixture.timeline(""""children": []"""))
        val css = File(project.dir, "Proj.css")
        css.delete()
        css.mkdirs()
        val result = ProjectValidator(project.dir, File(project.dir, "Proj.json")).validate()
        assertProblem(result, "the CSS file for this timeline is missing")
    }

    @Test
    fun fileContainingOnlyNullIsReported() {
        assertProblem(fixture.validate("null"), "Proj.json", "the file contains only null")
    }
}
