package com.tdn.timeline

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.ValidationResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Validation of individual timeline and history structures. */
class ProjectValidatorDetailsTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private lateinit var previousLoader: ClassLoader
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = folder.newFolder("Project")
        val classpath = folder.newFolder("classpath")
        File(classpath, "history").mkdirs()
        previousLoader = Thread.currentThread().contextClassLoader
        Thread.currentThread().contextClassLoader = classpath.toURI().toURL().let {
            java.net.URLClassLoader(arrayOf(it), previousLoader)
        }
        File(dir, "Project.css").writeText("css")
    }

    @After
    fun tearDown() {
        (Thread.currentThread().contextClassLoader as java.net.URLClassLoader).close()
        Thread.currentThread().contextClassLoader = previousLoader
    }

    private fun timeline(): JsonObject = JsonParser.parseString(
        """
        {"name":"T","timespan":{"start":"1","end":"50"},
         "config":{"importanceHeights":{"major":30,"minor":10},
                   "importanceYOffsets":{"major":20,"minor":8},
                   "importanceXOffsets":{"major":5,"minor":2}},
         "channels":[{"name":"C","resources":"detail"}]}
        """,
    ).asJsonObject

    private fun json(s: String) = JsonParser.parseString(s)

    private fun history(dynasties: String): String =
        """{"name":"H","dynastyGroups":[{"name":"G","dynasties":$dynasties}]}"""

    private val person =
        """{"name":"Ann","importance":"major","timespan":{"start":"10","end":"40"}}"""

    private fun run(
        t: JsonObject = timeline(),
        h: String = history("""[{"name":"D","people":[$person]}]"""),
    ): ValidationResult {
        File(dir.parentFile, "classpath/history/detail.json").writeText(h)
        val input = File(dir, "Project.json")
        input.writeText(t.toString())
        return ProjectValidator(dir, input).validate()
    }

    private fun expectError(r: ValidationResult, text: String) {
        val errors = r.errors.map { it.format() }
        assertTrue("Expected <$text> in $errors", errors.any { it.contains(text) })
        assertNull(r.project)
    }

    @Test
    fun timelineFieldsOfTheWrongShapeAreReportedTogether() {
        val t = timeline()
        t.add("timespan", com.google.gson.JsonPrimitive("10"))
        t.add("config", json("[]"))
        t.add("channels", json("{}"))
        val r = run(t)
        expectError(r, "timespan: the timespan must be a JSON object")
        expectError(r, "config: the config must be a JSON object")
        expectError(r, "channels: channels must be a JSON array")
    }

    @Test
    fun arrayAtTheTopOfATimelineIsReported() {
        val input = File(dir, "Project.json")
        input.writeText("[]")
        expectError(ProjectValidator(dir, input).validate(), "Project.json: the timeline file must contain a JSON object")
        input.delete()
        expectError(ProjectValidator(dir, input).validate(), "the timeline file does not exist")
    }

    @Test
    fun missingEmptyAndMalformedConfigsAreReported() {
        val missing = timeline().apply { remove("config") }
        assertTrue(run(missing).errors.any { it.path == "config" })
        val empty = timeline().apply { add("config", json("{}")) }
        expectError(run(empty), "config: the config is empty")
        val bad = timeline()
        bad.getAsJsonObject("config").remove("importanceHeights")
        bad.getAsJsonObject("config").add("importanceYOffsets", json("[]"))
        val r = run(bad)
        expectError(r, "config.importanceHeights: the config has no importanceHeights")
        expectError(r, "config.importanceYOffsets: importanceYOffsets must be a JSON object")
    }

    @Test
    fun malformedChannelsAreReportedAndRepeatedMissingHistoryIsReportedOnce() {
        val t = timeline()
        t.add(
            "channels",
            json(
                """["bad",{"name":"None"},{"name":"Blank","resources":" "},
                    {"name":"List","resources":["detail"]},
                    {"name":"A","resources":"absent"},{"name":"B","resources":"absent"}]""",
            ),
        )
        val r = run(t)
        expectError(r, "channels[0]: a channel must be a JSON object")
        for (i in 1..2) expectError(r, "channels[$i].resources")
        expectError(r, "channels[3].resources (List): resources must be a comma-separated string")
        assertEquals(1, r.errors.count { it.file == "history/absent.json" })
    }

    @Test
    fun sharedHistoryIsLoadedOnceAndItsContentMustBeAnObject() {
        val t = timeline()
        t.add("channels", json("""[{"name":"A","resources":"detail"},{"name":"B","resources":"detail, detail"}]"""))
        val good = run(t, """{"name":"H","backgroungEvents":[],"dynastyGroups":[]}""")
        assertEquals(1, good.warnings.count { it.message.contains("backgroungEvents") })
        assertEquals(setOf("detail"), good.project!!.loadedResources)
        expectError(run(h = "[]"), "history/detail.json: the history file must contain a JSON object")
        expectError(run(h = "{broken"), "history/detail.json: the file is not valid JSON")
    }

    @Test
    fun importanceMissingFromOnlySomeSettingsNamesOnlyThoseSettings() {
        val one = timeline()
        one.getAsJsonObject("config").getAsJsonObject("importanceHeights").remove("major")
        val r1 = run(one)
        expectError(r1, """importance "major" is not configured: config.importanceHeights has no entry for it; 1 person uses it""")
        assertEquals(1, r1.errors.size)

        val two = timeline()
        two.getAsJsonObject("config").getAsJsonObject("importanceHeights").remove("major")
        two.getAsJsonObject("config").getAsJsonObject("importanceXOffsets").remove("major")
        val r2 = run(two)
        expectError(r2, """importance "major" is not configured: config.importanceHeights and config.importanceXOffsets have no entry for it""")
        assertFalse(r2.errors.any { it.message.contains("importanceYOffsets") })

        val separate = run(
            h = history(
                """[{"name":"D","people":[
                  {"name":"A","importance":"petty","timespan":{"start":"1","end":"2"}},
                  {"name":"B","importance":"semimajor","timespan":{"start":"1","end":"2"}}]}]""",
            ),
        )
        assertEquals(2, separate.errors.size)
        expectError(separate, """importance "petty"""")
        expectError(separate, """importance "semimajor"""")
    }

    @Test
    fun malformedHistoryStructuresAreReportedWithTheirPaths() {
        expectError(
            run(h = """{"name":"H","dynastyGroups":{}}"""),
            "dynastyGroups: dynastyGroups must be a JSON array",
        )
        val r = run(
            h = """{"name":"H","timespan":{"start":"bad"},"dynastyGroups":[
                "bad",
                {"name":"Not a list","dynasties":{}},
                {"name":"G","dynasties":[
                  "bad",
                  {"name":"Bad header","headerStart":"10 bc","people":[]},
                  {"name":"Not a list","people":{}},
                  {"name":"D","people":["bad",
                     {"name":"Bad span","importance":"minor","timespan":"10"}
                  ]}
                ]}
            ]}""",
        )
        expectError(r, """timespan.start (H): start "bad" is not a readable date""")
        expectError(r, "dynastyGroups[0]: a dynasty group must be a JSON object")
        expectError(r, "dynastyGroups[1].dynasties (Not a list): dynasties must be a JSON array")
        expectError(r, "dynastyGroups[2].dynasties[0]: a dynasty must be a JSON object")
        expectError(r, """dynastyGroups[2].dynasties[1].headerStart (Bad header): headerStart "10 bc" is not a readable date ("BC" must be upper case)""")
        expectError(r, "dynastyGroups[2].dynasties[2].people (Not a list): people must be a JSON array")
        expectError(r, "dynastyGroups[2].dynasties[3].people[0]: a person must be a JSON object")
        expectError(r, "dynastyGroups[2].dynasties[3].people[1].timespan (Bad span): the timespan must be a JSON object")
    }

    @Test
    fun malformedEventsAndTimespansAreReported() {
        val r = run(
            h = """{"name":"H","backgroundEvents":{},"dynastyGroups":[{"name":"G","dynasties":[
              {"name":"D","people":[
                {"name":"Ann","importance":"major","foregroundEvents":[
                  "bad",
                  {"name":"No span"},
                  {"name":"Objects","timespan":{"start":{},"end":[],"duration":{}}},
                  {"name":"Bad duration","timespan":{"start":"10","duration":"xy"}},
                  {"name":"Empty","timespan":{}}
                ]}
              ]}
            ]}]}""",
        )
        expectError(r, "backgroundEvents: backgroundEvents must be a JSON array")
        val p = "dynastyGroups[0].dynasties[0].people[0].foregroundEvents"
        expectError(r, "$p[0]: an event must be a JSON object")
        expectError(r, "$p[1] (No span): the event has no timespan")
        expectError(r, "$p[2].timespan.start (Objects): start must be a date string")
        expectError(r, "$p[2].timespan.end (Objects): end must be a date string")
        expectError(r, """$p[3].timespan.duration (Bad duration): duration "xy" is not a number followed by a unit""")
        assertTrue(r.warnings.toString(), r.warnings.any { it.path == "$p[4].timespan" })
    }

    @Test
    fun timelineWithoutAnEndIsReported() {
        val t = timeline()
        t.add("timespan", json("""{"start":"1"}"""))
        expectError(run(t), "timespan.end (T): the timeline timespan has no readable end")
    }

    @Test
    fun nestedUnknownContentIsAnErrorAndPlainUnknownValuesAreWarnings() {
        val t = timeline()
        t.add("legacy", json("""{"inner":{"people":[]}}"""))
        t.add("notes", json(""""just a note""""))
        t.add("yStart", json("0"))
        val r = run(t)
        expectError(r, """legacy (T): unknown field "legacy" holds people, dynasties or events""")
        assertEquals(listOf("notes"), r.warnings.map { it.path })
    }
}
