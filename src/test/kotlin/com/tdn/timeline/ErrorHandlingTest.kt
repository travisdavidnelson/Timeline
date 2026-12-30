package com.tdn.timeline

import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * Error handling: every problem type, several problems in one run, untouched output after a
 * failure, failed writes, mixed results, unknown projects, the skipped history folder and exit codes.
 *
 * Each test builds its own project root in a temporary folder. History files are read from the
 * history folder of that temporary root.
 */
class ErrorHandlingTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val config = """
        "config": {
          "defaultPersonStyle": "human", "pixelsPerYear": 10, "heightInPixels": 1000,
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

    private val goodHistory = """
        {"name": "Good", "dynastyGroups": [{"name": "G", "dynasties": [{"name": "D", "people": [
          {"name": "Ann", "importance": "major", "timespan": {"start": "10", "end": "40"}}]}]}]}
    """

    /** Creates root/<project>/<project>.json and .css, and returns the project folder. */
    private fun project(root: File, name: String, json: String, css: Boolean = true): File {
        val dir = File(root, name).apply { mkdirs() }
        if (!File(root, "history").exists()) copyHistoryTo(root)
        File(dir, "$name.json").writeText(json)
        if (css) File(dir, "$name.css").writeText("css\n")
        return dir
    }

    private fun timelineJson(channels: String = "", extra: String = ""): String =
        """{"name": "T", "timespan": {"start": "1", "end": "50"}, $config $extra $channels}"""

    private fun channel(resources: String) = ""","channels": [{"name": "C", "resources": "$resources"}]"""

    private fun validate(dir: File, name: String) =
        ProjectValidator(dir, File(dir, "$name.json")).validate()

    private fun errors(dir: File, name: String) = validate(dir, name).errors.map { it.format() }
    private fun warnings(dir: File, name: String) = validate(dir, name).warnings.map { it.format() }

    private fun root(): File = folder.newFolder()

    // ---- problem types ----

    @Test
    fun validProjectHasNoProblems() {
        val dir = project(root(), "Good", timelineJson())
        assertEquals(emptyList<String>(), validate(dir, "Good").problems.map { it.format() })
    }

    @Test
    fun invalidJsonIsReported() {
        val dir = project(root(), "Bad", """{"name": "T", """)
        val e = errors(dir, "Bad")
        assertEquals(1, e.size)
        assertTrue(e[0], e[0].startsWith("ERROR Bad.json: the file is not valid JSON"))
    }

    @Test
    fun missingCssIsReported() {
        val dir = project(root(), "NoCss", timelineJson(), css = false)
        assertTrue(errors(dir, "NoCss").any { it.contains("NoCss.css") && it.endsWith("the CSS file for this timeline is missing") })
    }

    @Test
    fun missingGradientDefsIsReported() {
        val dir = project(root(), "Good", timelineJson())
        val result = ProjectValidator(dir, File(dir, "Good.json"), File(folder.root, "missing-gradientDefs.txt")).validate()
        assertTrue(result.errors.any { it.message.startsWith("the gradient definitions file is missing") })
    }

    @Test
    fun missingHistoryFileIsReported() {
        val dir = project(root(), "NoHistory", timelineJson(channel("no-such-history")))
        assertEquals(
            listOf("ERROR history/no-such-history.json (C): the history file is missing (named by channel resource \"no-such-history\"); looked for " + File(dir.parentFile, "history/no-such-history.json").absolutePath),
            errors(dir, "NoHistory"),
        )
    }

    @Test
    fun missingRequiredFieldsAreReported() {
        val dir = project(root(), "Missing", """{"timespan": {"end": "50"}, $config}""")
        val e = errors(dir, "Missing")
        assertTrue(e.toString(), e.contains("ERROR Missing.json: name: name is missing"))
        assertTrue(e.toString(), e.contains("ERROR Missing.json: timespan.start: the timeline timespan has no readable start"))

        val noConfig = project(root(), "NoConfig", """{"name": "T", "timespan": {"start": "1", "end": "50"}}""")
        assertTrue(errors(noConfig, "NoConfig").contains("ERROR NoConfig.json: config: the timeline has no config"))

        val noTimespan = project(root(), "NoSpan", """{"name": "T", $config}""")
        assertTrue(errors(noTimespan, "NoSpan").contains("ERROR NoSpan.json: timespan: the timeline has no timespan"))
    }

    @Test
    fun emptyAmericaStyleFileIsReported() {
        val dir = project(root(), "Empty", "{}")
        assertEquals(listOf("ERROR Empty.json: the timeline file is empty: it has no name, timespan, config or channels"), errors(dir, "Empty"))
    }

    @Test
    fun unreadableDatesIncludingLowerCaseBcAreReported() {
        val dir = project(root(), "Dates", """{"name": "T", "timespan": {"start": "50 bc", "end": "soon"}, $config}""")
        val e = errors(dir, "Dates")
        assertTrue(e.toString(), e.contains("ERROR Dates.json: timespan.start (T): start \"50 bc\" is not a readable date (\"BC\" must be upper case)"))
        assertTrue(e.toString(), e.contains("ERROR Dates.json: timespan.end (T): end \"soon\" is not a readable date"))
    }

    @Test
    fun badAndUnitlessDurationsAreReported() {
        val dir = project(root(), "Durations", timelineJson(extra = ""","backgroundEvents": [
            {"name": "No unit", "timespan": {"start": "5", "duration": "5"}},
            {"name": "Bad", "timespan": {"start": "5", "duration": "xy"}}]"""))
        val e = errors(dir, "Durations")
        assertTrue(e.toString(), e.any { it.contains("(No unit)") && it.endsWith("duration \"5\" has no unit (use y, m, w or d)") })
        assertTrue(e.toString(), e.any { it.contains("(Bad)") && it.endsWith("duration \"xy\" is not a number followed by a unit") })
    }

    @Test
    fun endBeforeStartIsAWarning() {
        val dir = project(root(), "Order", timelineJson(extra = ""","backgroundEvents": [
            {"name": "Backwards", "timespan": {"start": "20", "end": "10"}}]"""))
        assertEquals(emptyList<String>(), errors(dir, "Order"))
        assertEquals(
            listOf("WARNING Order.json: backgroundEvents[0].timespan (Backwards): the end (10) is before the start (20)"),
            warnings(dir, "Order"),
        )
    }

    @Test
    fun unknownFieldsAreWarningsUnlessTheyHoldContent() {
        val dir = project(root(), "Unknown", timelineJson(extra = ""","colour": "red", "politicalDynastyGroups": [{"name": "G", "dynasties": []}]"""))
        assertEquals(
            listOf("ERROR Unknown.json: politicalDynastyGroups (T): unknown field \"politicalDynastyGroups\" holds people, dynasties or events, which are ignored"),
            errors(dir, "Unknown"),
        )
        assertEquals(listOf("WARNING Unknown.json: colour (T): unknown field \"colour\" is ignored"), warnings(dir, "Unknown"))
    }

    @Test
    fun severalProblemsAreReportedInOneRun() {
        val dir = project(root(), "Many", """{"timespan": {"start": "3 bc", "end": "50"}, $config, "channels": [{"name": "C", "resources": "no-such-history"}]}""", css = false)
        val e = errors(dir, "Many")
        assertTrue(e.toString(), e.size >= 4)
        assertTrue(e.any { it.contains("CSS file") })
        assertTrue(e.any { it.contains("name is missing") })
        assertTrue(e.any { it.contains("\"3 bc\"") })
        assertTrue(e.any { it.contains("history file is missing") })
    }

    // ---- history content, using the test history files ----

    @Test
    fun historyProblemsNameTheFilePathAndPerson() {
        val dir = project(root(), "HistoryProject", timelineJson(channel("test-history")))
        val result = validate(dir, "HistoryProject")
        // test-history uses importance minor and major, both configured, so it is clean.
        assertEquals(result.problems.map { it.format() }.toString(), 0, result.errors.size)
    }

    @Test
    fun missingImportanceIsReportedOncePerLevelAgainstTheProjectConfig() {
        val dir = project(root(), "Importance", timelineJson(channel("test-history")).replace("\"minor\": 10", "\"minor\": 10").replace("\"major\": 30, ", ""))
        val e = errors(dir, "Importance")
        assertEquals(e.toString(), 1, e.size)
        assertTrue(e[0], e[0].startsWith("ERROR Importance.json: config: importance \"major\" is not configured: config.importanceHeights has no entry for it;"))
        assertTrue(e[0], e[0].contains("history/test-history.json"))
    }

    // ---- output and exit codes ----

    private fun generate(dir: File, name: String): Pair<GenerationResult, CapturedOutput> {
        lateinit var result: GenerationResult
        val output = captureOutput { result = TimelineBuilder(dir, File(dir, "$name.json")).generateTimeline() }
        return result to output
    }

    @Test
    fun failedProjectLeavesExistingOutputUntouched() {
        val dir = project(root(), "Broken", "{}", css = true)
        val output = File(dir, "output").apply { mkdirs() }
        for (ext in listOf("css", "html", "svg")) File(output, "Broken.$ext").writeText("old $ext")
        val (result, _) = generate(dir, "Broken")
        assertFalse(result.succeeded)
        for (ext in listOf("css", "html", "svg")) assertEquals("old $ext", File(output, "Broken.$ext").readText())
    }

    @Test
    fun failedProjectCreatesNoOutputFolder() {
        val dir = project(root(), "Broken", "{}")
        generate(dir, "Broken")
        assertFalse(File(dir, "output").exists())
    }

    @Test
    fun failedWriteIsReportedAndLeavesNoTemporaryFiles() {
        assumeTrue("needs a user who cannot write to a read-only folder", System.getProperty("user.name") != "root")
        val dir = project(root(), "Good", timelineJson())
        val output = File(dir, "output").apply { mkdirs() }
        File(output, "Good.svg").writeText("old svg")
        output.setWritable(false)
        try {
            val (result, captured) = generate(dir, "Good")
            assertFalse(result.succeeded)
            assertTrue(captured.err, captured.err.contains("unexpected program error"))
            assertEquals("old svg", File(output, "Good.svg").readText())
            assertEquals(emptyList<String>(), output.list()!!.filter { it.endsWith(".tmp") })
        } finally {
            output.setWritable(true)
        }
    }

    @Test
    fun successfulWriteReplacesOldOutputAndLeavesNoTemporaryFiles() {
        val dir = project(root(), "Good", timelineJson())
        val output = File(dir, "output").apply { mkdirs() }
        File(output, "Good.svg").writeText("old svg")
        val (result, _) = generate(dir, "Good")
        assertTrue(result.succeeded)
        assertTrue(File(output, "Good.svg").readText().contains("<svg"))
        assertEquals(listOf("Good.css", "Good.html", "Good.svg"), output.list()!!.sorted())
    }

    private fun runCommand(vararg args: String): Pair<Int, CapturedOutput> {
        var code = -1
        val output = captureOutput { code = TimelineCommand.run(arrayOf(*args)) }
        return code to output
    }

    @Test
    fun mixedSuccessAndFailureExitWithOne() {
        val root = root()
        project(root, "Good", timelineJson())
        project(root, "Broken", "{}")
        val (code, output) = runCommand(root.path)
        assertEquals(1, code)
        assertTrue(Files.exists(File(root, "Good/output/Good.svg").toPath()))
        assertFalse(File(root, "Broken/output").exists())
        assertTrue(output.out, output.out.contains("Good/Good.json: OK, 0 errors, 0 warnings"))
        assertTrue(output.out, output.out.contains("Broken/Broken.json: FAILED, 1 error, 0 warnings"))
        assertTrue(output.out, output.out.contains("1 succeeded, 1 failed, 1 error, 0 warnings"))
    }

    @Test
    fun allSuccessfulExitWithZero() {
        val root = root()
        project(root, "Good", timelineJson())
        assertEquals(0, runCommand(root.path).first)
    }

    @Test
    fun warningsDoNotChangeTheExitCode() {
        val root = root()
        project(root, "Warn", timelineJson(extra = ""","colour": "red""""))
        val (code, output) = runCommand(root.path)
        assertEquals(0, code)
        assertTrue(output.out.contains("Warn/Warn.json: OK, 0 errors, 1 warning"))
    }

    @Test
    fun usageAndBadRootExitWithTwo() {
        assertEquals(2, runCommand().first)
        assertEquals(2, runCommand(File(folder.root, "missing").path).first)
        assertEquals(2, runCommand(folder.newFile("file.txt").path).first)
    }

    @Test
    fun unknownProjectNameIsAClearError() {
        val root = root()
        project(root, "Good", timelineJson())
        val (code, output) = runCommand(root.path, "NoSuchProject")
        assertEquals(1, code)
        assertTrue(output.err, output.err.contains("ERROR unknown project NoSuchProject"))
        assertTrue(output.out.contains("NoSuchProject: FAILED, unknown project"))
    }

    @Test
    fun historyFolderIsNotAProjectWhenNoNamesAreGiven() {
        val root = root()
        project(root, "Good", timelineJson())
        File(root, "history").mkdirs()
        val (code, output) = runCommand(root.path)
        assertEquals(0, code)
        assertFalse(output.out.contains("Found project folder history"))
        assertTrue(output.out.contains("Found projects [Good]"))
    }

    @Test
    fun projectFolderWithoutJsonIsAnError() {
        val root = root()
        File(root, "Empty").mkdirs()
        val (code, output) = runCommand(root.path)
        assertEquals(1, code)
        assertTrue(output.err.contains("no .json timeline file"))
    }

    @Test
    fun problemsCarrySeverity() {
        val dir = project(root(), "Empty", "{}")
        assertEquals(Severity.ERROR, validate(dir, "Empty").problems[0].severity)
    }

    @Test
    fun historyContentProblemsNameTheFilePathAndPerson() {
        val dir = project(root(), "Problems", timelineJson(channel("problem-history")))
        val e = errors(dir, "Problems")
        val w = warnings(dir, "Problems")
        assertTrue(e.toString(), e.contains("ERROR history/problem-history.json: dynastyGroups[1].dynasties[0] (Empty dynasty): the dynasty has no people"))
        assertTrue(e.toString(), e.contains("ERROR history/problem-history.json: dynastyGroups[1].dynasties[1].people[0] (No dates): the person has no timespan and no titles or events to infer one from"))
        assertTrue(e.toString(), e.any { it.startsWith("ERROR Problems.json: config: importance \"petty\" is not configured") && it.contains("1 person uses it, for example Odd importance (history/problem-history.json)") })
        assertTrue(e.toString(), e.contains("ERROR history/problem-history.json: dynastyGroups[1].dynasties[1].people[2].name: name is missing"))
        assertTrue(e.toString(), e.any { it.contains("titles[0].timespan.start (king)") && it.contains("\"6 Bc\" is not a readable date") })
        assertTrue(w.toString(), w.contains("WARNING history/problem-history.json: dynastyGroups[0] (Empty group): the dynasty group has no dynasties, so nothing is drawn for it"))
    }
}
