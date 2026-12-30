package com.tdn.timeline

import com.tdn.timeline.util.TimelineClock
import com.tdn.util.FileUtilities
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Edge cases of file reading, duration-only timespans and repeated generation. */
class EdgeCasesTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun readingADirectoryIsReportedAndGivesNoContent() {
        val directory = folder.newFolder("dir")
        lateinit var contents: String
        val output = captureOutput { contents = FileUtilities.getFileContents(directory) }
        assertEquals("", contents)
        assertTrue(output.err.contains("FileNotFoundException") || output.err.contains("IOException"))
    }

    @Test
    fun generatingTwiceReusesTheExistingOutputFolder() {
        // A fixed clock keeps the generation time in the nameplate the same in both runs.
        TimelineClock.useClock(Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC)).use {
            generateTwiceAndCompare()
        }
    }

    private fun generateTwiceAndCompare() {
        val project = folder.newFolder("AncientNearEast")
        copyHistoryTo(folder.root)
        val source = File("src/main/resources/AncientNearEast")
        for (name in listOf("AncientNearEast.json", "AncientNearEast.css")) {
            Files.copy(File(source, name).toPath(), File(project, name).toPath())
        }
        val input = File(project, "AncientNearEast.json")
        captureOutput { TimelineBuilder(project, input).generateTimeline() }
        val first = File(project, "output/AncientNearEast.svg").readText()
        captureOutput { TimelineBuilder(project, input).generateTimeline() }
        assertEquals(first, File(project, "output/AncientNearEast.svg").readText())
    }
}
