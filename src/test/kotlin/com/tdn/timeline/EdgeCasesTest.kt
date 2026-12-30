package com.tdn.timeline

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
        val project = folder.newFolder("YearZero")
        val source = File("src/main/resources/YearZero")
        for (name in listOf("YearZero.json", "YearZero.css")) {
            Files.copy(File(source, name).toPath(), File(project, name).toPath())
        }
        val input = File(project, "YearZero.json")
        captureOutput { TimelineBuilder(project, input).generateTimeline() }
        val first = File(project, "output/YearZero.svg").readText()
        captureOutput { TimelineBuilder(project, input).generateTimeline() }
        assertEquals(first, File(project, "output/YearZero.svg").readText())
    }
}
