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
        copyHistoryTo(folder.root)
        Files.list(source).use { stream ->
            stream.filter { Files.isRegularFile(it) }.forEach { Files.copy(it, target.resolve(it.fileName)) }
        }
        return target
    }

    private fun copyRoot(): Path {
        val root = folder.newFolder("root").toPath()
        copyHistoryTo(root.toFile())
        for (name in listOf("AncientNearEast", "RomanEmpire")) {
            val project = copyProject(name)
            Files.move(project, root.resolve(name))
        }
        return root
    }

    @Test
    fun generatesCssHtmlAndSvg() {
        val project = copyProject("AncientNearEast")
        var timeline: GenerationResult? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("AncientNearEast.json").toFile()).generateTimeline() }
        assertEquals("World History", timeline!!.timeline!!.name)
        assertEquals("AncientNearEast", timeline!!.timeline!!.id)
        for (extension in listOf("css", "html", "svg")) {
            assertTrue(Files.exists(project.resolve("output/AncientNearEast." + extension)))
        }
        assertTrue(output.out.contains("Done generating timeline AncientNearEast"))
        assertTrue(output.out.contains("Generating timeline AncientNearEast from "))
    }

    @Test
    fun missingCssIsCaughtAndReported() {
        val project = copyProject("AncientNearEast")
        Files.delete(project.resolve("AncientNearEast.css"))
        var timeline: GenerationResult? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("AncientNearEast.json").toFile()).generateTimeline() }
        assertFalse(timeline!!.succeeded)
        assertTrue(output.err.contains("the CSS file for this timeline is missing"))
        assertFalse(Files.exists(project.resolve("output")))
    }

    @Test
    fun questionableEmptyProjectIsReportedAndWritesNothing() {
        val project = copyProject("America")
        var timeline: GenerationResult? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("America.json").toFile()).generateTimeline() }
        assertFalse(timeline!!.succeeded)
        assertTrue(output.err.contains("America.json: the timeline file is empty"))
        assertFalse(output.err.contains("NullPointerException"))
    }

    @Test
    fun nullJsonReturnsNull() {
        val project = folder.newFolder("Null").toPath()
        Files.writeString(project.resolve("Null.json"), "null")
        var timeline: GenerationResult? = null
        val output = captureOutput { timeline = TimelineBuilder(project.toFile(), project.resolve("Null.json").toFile()).generateTimeline() }
        assertNull(timeline!!.timeline)
        assertFalse(timeline!!.succeeded)
        assertTrue(output.err.contains("Null.json: the file contains only null"))
    }

    @Test
    fun commandLineGeneratesNamedProjects() {
        val root = copyRoot()
        val output = captureOutput { TimelineCommand.run(arrayOf(root.toString(), "AncientNearEast")) }
        assertTrue(output.out.contains("Found projects [AncientNearEast]"))
        assertTrue(Files.exists(root.resolve("AncientNearEast/output/AncientNearEast.svg")))
        assertFalse(Files.exists(root.resolve("RomanEmpire/output")))
    }

    @Test
    fun commandLineWithoutProjectsGeneratesEveryFolder() {
        val root = copyRoot()
        Files.writeString(root.resolve("readme.txt"), "not a project")
        val broken = Files.createDirectory(root.resolve("Broken"))
        Files.writeString(broken.resolve("Broken.json"), "{}")
        Files.writeString(broken.resolve("Broken.css"), "")
        val output = captureOutput { TimelineCommand.run(arrayOf(root.toString())) }
        assertTrue(output.out.contains("Found project folder AncientNearEast"))
        assertTrue(Files.exists(root.resolve("AncientNearEast/output/AncientNearEast.html")))
        assertTrue(output.out.contains("Found project folder RomanEmpire"))
        assertTrue(Files.exists(root.resolve("RomanEmpire/output/RomanEmpire.html")))
        assertTrue(output.out.contains("Found project folder Broken"))
        assertTrue(output.out.contains("Broken/Broken.json: FAILED"))
        assertFalse(Files.exists(root.resolve("Broken/output")))
    }

    @Test
    fun commandLineReportsUsageAndBadRoots() {
        val usage = captureOutput { TimelineCommand.run(arrayOf()) }
        assertTrue(usage.err.startsWith("Usage: bin/timeline.sh [--check]"))

        val missing = folder.root.resolve("missing").toString()
        val missingOutput = captureOutput { TimelineCommand.run(arrayOf(missing)) }
        assertEquals("Root path does not exist " + missing + "\n", missingOutput.err)

        val file = folder.newFile("file.txt").absolutePath
        val fileOutput = captureOutput { TimelineCommand.run(arrayOf(file)) }
        assertEquals("Root path is not a directory " + file + "\n", fileOutput.err)
    }

    @Test
    fun timelineIdUsesTheFileNameBeforeTheFirstDot() {
        val project = copyProject("AncientNearEast")
        val dotted = project.resolve("AncientNearEast.v2.json")
        Files.copy(project.resolve("AncientNearEast.json"), dotted)
        Files.copy(project.resolve("AncientNearEast.css"), project.resolve("AncientNearEast.css"))
        var timeline: GenerationResult? = null
        captureOutput { timeline = TimelineBuilder(project.toFile(), dotted.toFile()).generateTimeline() }
        assertEquals("AncientNearEast", timeline!!.timeline!!.id)
        assertTrue(File(project.toFile(), "output/AncientNearEast.svg").exists())
    }
}
