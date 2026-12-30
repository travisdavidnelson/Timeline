package com.tdn.util

import com.tdn.timeline.TimelineItem
import com.tdn.timeline.captureOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileNotFoundException
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class FileUtilitiesTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun readsFileLinesWithUnixLineEndings() {
        val file = folder.newFile("sample.txt")
        Files.write(file.toPath(), "one\r\ntwo".toByteArray(StandardCharsets.UTF_8))
        assertEquals("one\ntwo\n", FileUtilities.getFileContents(file))
        assertEquals("one\ntwo\n", FileUtilities.getFileContents(file.path))
    }

    @Test
    fun emptyFileGivesEmptyText() {
        assertEquals("", FileUtilities.getFileContents(folder.newFile("empty.txt")))
    }

    @Test
    fun missingFileIsReportedAndThrows() {
        val missing = folder.root.resolve("missing.txt")
        var thrown: Exception? = null
        val output = captureOutput {
            try {
                FileUtilities.getFileContents(missing)
            } catch (e: FileNotFoundException) {
                thrown = e
            }
        }
        assertNotNull(thrown)
        assertEquals(missing.absolutePath, thrown!!.message)
        assertEquals("File " + missing + " does not exist.\n", output.err)
    }
}

class ModelBuilderTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    @Test
    fun readsClasspathHistoryResources() {
        val history = ModelBuilder<TimelineItem>().deserialize(TimelineItem::class.java, "history/ancient-rome.json")
        assertNotNull(history)
        assertTrue(history!!.children.isNotEmpty())
    }

    @Test(expected = NullPointerException::class)
    fun missingClasspathResourceFailsWithNullPointer() {
        ModelBuilder<TimelineItem>().deserialize(TimelineItem::class.java, "history/does-not-exist.json")
    }

    @Test
    fun readsFilesAndStrings() {
        val file = folder.newFile("t.json")
        Files.write(file.toPath(), """{"name": "From file"}""".toByteArray(StandardCharsets.UTF_8))
        assertEquals("From file", ModelBuilder<TimelineItem>().deserialize(TimelineItem::class.java, file)!!.name)
        assertEquals("From string", ModelBuilder<TimelineItem>().fromString(TimelineItem::class.java, """{"name": "From string"}""")!!.name)
        assertNull(ModelBuilder<TimelineItem>().fromString(TimelineItem::class.java, "null"))
    }
}
