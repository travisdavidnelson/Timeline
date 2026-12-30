package com.tdn.timeline

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files

/** History files read from the timeline root, and the check-only command. */
class FolderHistoryAndCheckTest {
    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val history = """
        {"name": "H", "dynastyGroups": [{"name": "G", "dynasties": [{"name": "D", "people": [
          {"name": "Original Person", "importance": "major", "style": "human", "timespan": {"start": "10", "end": "40"}}]}]}]}
    """

    private fun writeHistory(root: File, name: String, content: String = history): File {
        val dir = File(root, "history").apply { mkdirs() }
        return File(dir, "$name.json").apply { writeText(content) }
    }

    private fun project(root: File, name: String = "P", resource: String = "h", recursive: Boolean = false): File {
        val dir = File(root, name).apply { mkdirs() }
        val json = JsonObject()
        json.addProperty("name", name)
        json.add("timespan", JsonParser.parseString("""{"start": "1", "end": "100"}"""))
        json.add("config", JsonParser.parseString(ProjectFixture.CONFIG))
        if (recursive) {
            json.addProperty("resources", resource)
        } else {
            val channels = JsonParser.parseString("""[{"name": "C"}]""").asJsonArray
            channels[0].asJsonObject.addProperty("resources", resource)
            json.add("channels", channels)
        }
        File(dir, "$name.json").writeText(json.toString())
        File(dir, "$name.css").writeText(ProjectFixture.DEFAULT_CSS)
        return dir
    }

    private data class Run(val code: Int, val out: String, val err: String) {
        val all: String get() = out + err
    }

    private fun command(vararg args: String): Run {
        var code = -1
        val output = captureOutput { code = TimelineCommand.run(arrayOf(*args)) }
        return Run(code, output.out, output.err)
    }

    private fun svg(root: File, name: String = "P") = File(root, "$name/output/$name.svg").readText()

    private fun assertHas(text: String, run: Run) = assertTrue("Expected <$text> in:\n" + run.all, run.all.contains(text))

    /** Everything in the folder, with contents and modification times, to prove that checking changes nothing. */
    private fun snapshot(root: File): Map<String, String> {
        val result = linkedMapOf<String, String>()
        root.walkTopDown().forEach { file ->
            val content = if (file.isFile) file.readBytes().toList().toString() else "directory"
            result[file.relativeTo(root).path] = content + " @ " + file.lastModified()
        }
        return result
    }

    @Test
    fun editedHistoryIsReadAgainWithoutRebuilding() {
        val root = folder.newFolder()
        val file = writeHistory(root, "h")
        project(root)
        assertEquals(0, command(root.path).code)
        assertTrue(svg(root).contains("Original Person"))

        file.writeText(history.replace("Original Person", "Edited Person"))
        val second = command(root.path, "P")
        assertEquals(second.all, 0, second.code)
        assertTrue(svg(root).contains("Edited Person"))
        assertFalse(svg(root).contains("Original Person"))

        file.writeText("{broken")
        val broken = command(root.path)
        assertEquals(1, broken.code)
        assertHas("history/h.json", broken)
        assertTrue("Previous output stays after a failure", svg(root).contains("Edited Person"))
    }

    @Test
    fun folderHistoryWinsOverABundledCopy() {
        val root = folder.newFolder()
        val bundled = folder.newFolder()
        writeHistory(bundled, "h", history.replace("Original Person", "Bundled Person"))
        writeHistory(root, "h", history.replace("Original Person", "Folder Person"))
        File(root, "history/rec.json").writeText(
            """{"name": "Rec", "children": [{"name": "Folder Recursive Person", "draw": "bar", "timespan": {"start": "10", "end": "40"}}]}""",
        )
        project(root, "P")
        project(root, "R", "rec", recursive = true)
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        URLClassLoader(arrayOf(bundled.toURI().toURL()), previous).use { loader ->
            thread.contextClassLoader = loader
            try {
                val run = command(root.path)
                assertEquals(run.all, 0, run.code)
                assertTrue(svg(root).contains("Folder Person"))
                assertFalse(svg(root).contains("Bundled Person"))
                assertTrue(svg(root, "R").contains("Folder Recursive Person"))

                File(root, "history/h.json").delete()
                val missing = command("--check", root.path, "P")
                assertEquals(1, missing.code)
                assertHas("the history file is missing", missing)
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    @Test
    fun bundledHistoryIsNotUsedWhenTheFolderHasNoCopy() {
        val root = folder.newFolder()
        val dir = project(root, "P", "ancient-rome")
        assertTrue(File("src/main/resources/history/ancient-rome.json").isFile)
        val checked = command("--check", root.path)
        assertEquals(1, checked.code)
        assertHas("looked for " + File(root, "history/ancient-rome.json").absolutePath, checked)

        var result: GenerationResult? = null
        captureOutput { result = TimelineBuilder(dir, File(dir, "P.json")).generateTimeline() }
        assertFalse(result!!.succeeded)
        assertFalse(File(dir, "output").exists())

        // A directory with the expected name is not a history file.
        File(root, "history/ancient-rome.json").mkdirs()
        assertHas("the history file is missing", command("--check", root.path, "P"))
    }

    @Test
    fun resourceNamesCannotLeaveTheHistoryFolder() {
        val root = folder.newFolder()
        writeHistory(root, "h")
        File(root, "outside.json").writeText(history)
        val absolute = File(root, "outside").absolutePath
        val names = listOf("../outside", "..", ".", "sub/inside", "..\\\\outside", absolute, "C:outside", "bad\u0000name")
        for (name in names) {
            project(root, "P", name)
            val run = command("--check", root.path, "P")
            assertEquals("name $name: " + run.all, 1, run.code)
            assertHas("is not allowed", run)
        }
        project(root, "R", "../outside", recursive = true)
        val generated = command(root.path, "R")
        assertEquals(1, generated.code)
        assertHas("must name a file directly inside the history folder", generated)
        assertFalse(File(root, "R/output").exists())
    }

    @Test
    fun symbolicLinksMustStayInsideTheHistoryFolder() {
        val root = folder.newFolder()
        val real = writeHistory(root, "h")
        val outside = File(root, "outside.json").apply { writeText(history) }
        Files.createSymbolicLink(File(root, "history/internal.json").toPath(), real.toPath())
        Files.createSymbolicLink(File(root, "history/external.json").toPath(), outside.toPath())

        project(root, "Internal", "internal")
        val internal = command("--check", root.path, "Internal")
        assertTrue(internal.all, internal.out.contains("Internal: OK"))

        project(root, "External", "external")
        val external = command("--check", root.path, "External")
        assertEquals(1, external.code)
        assertHas("points outside the history folder", external)
    }

    @Test
    fun unreadableHistoryFileIsReportedWithItsLocation() {
        val root = folder.newFolder()
        val file = writeHistory(root, "h")
        project(root)
        file.setReadable(false)
        try {
            assumeFalse("Running as a user that can read every file", file.canRead())
            val run = command("--check", root.path)
            assertEquals(1, run.code)
            assertHas("the history file could not be read from " + file.absolutePath, run)
        } finally {
            file.setReadable(true)
        }
    }

    @Test
    fun checkWritesNothingAndReportsEachProject() {
        val root = folder.newFolder()
        writeHistory(root, "h")
        project(root, "P")
        var before = snapshot(root)
        val first = command("--check", root.path)
        assertEquals(first.all, 0, first.code)
        assertEquals("", first.err)
        assertHas("P: OK, 1 timeline, 0 errors, 0 warnings", first)
        assertHas("Unused history files:\n  none", first)
        assertHas("Check only: no files were written.", first)
        assertEquals(before, snapshot(root))

        assertEquals(0, command(root.path).code)
        before = snapshot(root)
        val second = command("--check", root.path, "P")
        assertEquals(second.all, 0, second.code)
        assertEquals(before, snapshot(root))
    }

    @Test
    fun checkWithOnlyWarningsExitsSuccessfully() {
        val root = folder.newFolder()
        writeHistory(root, "h")
        writeHistory(root, "unused", """{"name": "U", "dynastyGroups": [{"name": "Empty", "dynasties": []}]}""")
        writeHistory(root, "warn", """{"name": "W", "dynastyGroups": [{"name": "Also empty", "dynasties": []}], "backgroundEvents": []}""")
        project(root, "P", "warn")
        project(root, "Other", "h")
        val run = command("--check", root.path)
        assertEquals(run.all, 0, run.code)
        assertHas("WARNING history/warn.json", run)
        assertHas("WARNING history/unused.json", run)
        assertHas("history/unused.json: OK, 0 errors, 1 warning", run)
        assertFalse(File(root, "P/output").exists())
    }

    @Test
    fun checkReportsEveryErrorAndExitsWithFailure() {
        val root = folder.newFolder()
        writeHistory(root, "h", "{broken")
        val p = project(root, "P")
        File(p, "P.css").delete()
        File(root, "Empty").mkdirs()
        writeHistory(root, "ok")
        project(root, "Good", "ok")
        val before = snapshot(root)

        val run = command("--check", root.path, "Good", "P", "Empty", "Unknown")
        assertEquals(1, run.code)
        assertHas("Good: OK", run)
        assertHas("P.css", run)
        assertHas("history/h.json: the file is not valid JSON", run)
        assertHas("Empty: FAILED", run)
        assertHas("unknown project Unknown", run)
        assertHas("1 project OK, 3 projects failed", run)
        assertFalse("A different project also uses only other files", run.out.contains("history/ok.json: OK"))
        assertEquals(before, snapshot(root))
    }

    @Test
    fun unusedHistoryIsCheckedSeparately() {
        val root = folder.newFolder()
        writeHistory(root, "h", """{"name": "H", "resources": "nested", "children": []}""")
        writeHistory(root, "nested", """{"name": "Nested", "children": []}""")
        writeHistory(root, "other")
        writeHistory(root, "unused", """{"name": "Unused", "children": [{"name": "Bad", "resources": "missing-unused"}]}""")
        File(root, "history/readme.txt").writeText("ignored")
        project(root, "R", "h", recursive = true)
        project(root, "Other", "other")

        val run = command("--check", root.path, "R")
        assertEquals(run.all, 1, run.code)
        assertHas("R: OK", run)
        assertHas("history/unused.json: FAILED", run)
        assertHas("history/missing-unused.json", run)
        assertFalse(run.all, run.all.contains("history/nested.json:"))
        assertFalse(run.all, run.all.contains("history/other.json:"))
        assertFalse(run.all, run.all.contains("history/h.json:"))

        // Generating selected projects does not depend on unused history files.
        val generated = command(root.path, "R")
        assertEquals(generated.all, 0, generated.code)
        assertFalse(generated.all.contains("Unused history files"))
    }

    @Test
    fun checkUsageErrorsExitWithCodeTwo() {
        val root = folder.newFolder()
        for (args in listOf(
            listOf("--check"),
            listOf("--unknown", root.path),
            listOf(root.path, "--check"),
            listOf("--check", root.path, "--check"),
        )) {
            val run = command(*args.toTypedArray())
            assertEquals(run.all, 2, run.code)
            assertTrue(run.err.startsWith("Usage: bin/timeline.sh [--check]"))
        }
        assertEquals(2, command("--check", File(root, "missing").path).code)
        assertEquals(2, command("--check", folder.newFile().path).code)

        val empty = command("--check", root.path)
        assertEquals(empty.all, 0, empty.code)
        assertHas("0 projects OK", empty)
    }
}
