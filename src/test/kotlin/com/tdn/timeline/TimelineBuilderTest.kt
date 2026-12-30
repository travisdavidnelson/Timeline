package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class TimelineBuilderTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private fun copyProject(name: String): Path {
        val source = Path.of("src", "main", "resources", name)
        val target = folder.newFolder(name).toPath()
        Files.list(source).use { stream ->
            stream.filter { Files.isRegularFile(it) }.forEach { Files.copy(it, target.resolve(it.fileName)) }
        }
        return target
    }

    private fun copyRoot(): Path {
        val root = folder.newFolder("root").toPath()
        for (name in listOf("YearZero", "RomanEmpire")) {
            val project = copyProject(name)
            Files.move(project, root.resolve(name))
        }
        return root
    }

    @Test
    fun generatesCssHtmlAndSvg() {
        val project = copyProject("YearZero")
        var timeline: Timeline? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("YearZero.json").toFile()).generateTimeline() }
        assertEquals("Year Zero", timeline!!.name)
        assertEquals("YearZero", timeline!!.id)
        for (extension in listOf("css", "html", "svg")) {
            assertTrue(Files.exists(project.resolve("output/YearZero." + extension)))
        }
        assertTrue(output.out.contains("Done generating timeline YearZero"))
        assertTrue(output.out.contains("Generating timeline {} from {}YearZero from "))
    }

    @Test
    fun missingCssIsCaughtAndReported() {
        val project = copyProject("YearZero")
        Files.delete(project.resolve("YearZero.css"))
        var timeline: Timeline? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("YearZero.json").toFile()).generateTimeline() }
        assertNotNull(timeline)
        assertTrue(output.err.contains("FileNotFoundException"))
        assertFalse(Files.exists(project.resolve("output")))
    }

    @Test
    fun questionableEmptyProjectIsCaughtAndStillReturnsTheTimeline() {
        val project = copyProject("America")
        var timeline: Timeline? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("America.json").toFile()).generateTimeline() }
        assertNotNull(timeline)
        assertTrue(output.err.contains("NullPointerException"))
    }

    @Test
    fun nullJsonReturnsNull() {
        val project = folder.newFolder("Null").toPath()
        Files.writeString(project.resolve("Null.json"), "null")
        var timeline: Timeline? = Timeline()
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("Null.json").toFile()).generateTimeline() }
        assertNull(timeline)
        assertTrue(output.err.contains("Parsed Timeline for input file"))
    }

    @Test
    fun commandLineGeneratesNamedProjects() {
        val root = copyRoot()
        val output = captureOutput { TimelineCommand.main(arrayOf(root.toString(), "YearZero")) }
        assertTrue(output.out.contains("Found projects [YearZero]"))
        assertTrue(Files.exists(root.resolve("YearZero/output/YearZero.svg")))
        assertFalse(Files.exists(root.resolve("RomanEmpire/output")))
    }

    @Test
    fun commandLineWithoutProjectsGeneratesEveryFolder() {
        val root = copyRoot()
        Files.writeString(root.resolve("readme.txt"), "not a project")
        val output = captureOutput { TimelineCommand.main(arrayOf(root.toString())) }
        assertTrue(output.out.contains("Found project folder YearZero"))
        assertTrue(Files.exists(root.resolve("YearZero/output/YearZero.html")))
        assertTrue(Files.exists(root.resolve("RomanEmpire/output/RomanEmpire.html")))
    }

    @Test
    fun commandLineReportsUsageAndBadRoots() {
        val usage = captureOutput { TimelineCommand.main(arrayOf()) }
        assertTrue(usage.err.startsWith("Usage: java -jar"))

        val missing = folder.root.resolve("missing").toString()
        val missingOutput = captureOutput { TimelineCommand.main(arrayOf(missing)) }
        assertEquals("Root path does not exist " + missing + "\n", missingOutput.err)

        val file = folder.newFile("file.txt").absolutePath
        val fileOutput = captureOutput { TimelineCommand.main(arrayOf(file)) }
        assertEquals("Root path is not a directory " + file + "\n", fileOutput.err)
    }

    @Test
    fun timelineIdUsesTheFileNameBeforeTheFirstDot() {
        val project = copyProject("YearZero")
        val dotted = project.resolve("YearZero.v2.json")
        Files.copy(project.resolve("YearZero.json"), dotted)
        Files.copy(project.resolve("YearZero.css"), project.resolve("YearZero.css"))
        var timeline: Timeline? = null
        captureOutput { timeline = TimelineBuilder(project.toFile(), dotted.toFile()).generateTimeline() }
        assertEquals("YearZero", timeline!!.id)
        assertTrue(File(project.toFile(), "output/YearZero.svg").exists())
    }
}
