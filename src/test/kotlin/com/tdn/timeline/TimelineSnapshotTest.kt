package com.tdn.timeline

import com.tdn.timeline.util.TimelineClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

/**
 * Compares generated timelines with stored output.
 * See src/test/resources/snapshots/README.md for instructions.
 */
@RunWith(Parameterized::class)
class TimelineSnapshotTest(private val project: String) {

    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun generatedOutputMatchesSnapshots() {
        val update = shouldUpdate()
        val source = SOURCE.resolve(project)
        val projectCopy = temporaryFolder.newFolder(project).toPath()
        val historyCopy = temporaryFolder.newFolder("history").toPath()
        for (history in files(SOURCE.resolve("history"), ".json")) {
            Files.copy(history, historyCopy.resolve(history.fileName))
        }
        val snapshotDirectory = SNAPSHOTS.resolve(project)
        val actualDirectory = ACTUAL.resolve(project)

        // Copy only inputs, so previously tracked output cannot hide a missing generated file.
        for (input in files(source, ".json", ".css")) {
            Files.copy(input, projectCopy.resolve(input.fileName))
        }

        val generated = sortedMapOf<String, ByteArray>()
        val diagnostics = StringBuilder()
        val logs = GenerationLog()

        val previousLocale = Locale.getDefault()
        val previousDisplayLocale = Locale.getDefault(Locale.Category.DISPLAY)
        val previousFormatLocale = Locale.getDefault(Locale.Category.FORMAT)
        val previousTimeZone = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale.US)
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            TimelineClock.useClock(FIXED_CLOCK).use {
                val inputs = files(projectCopy, ".json")
                assertTrue("No JSON input found for " + project, inputs.isNotEmpty())
                for (input in inputs) {
                    val log = generate(projectCopy, input, temporaryFolder.root.toPath())
                    logs.appendLog(log.fullLog()); logs.succeeded = logs.succeeded && log.succeeded
                    if (log.diagnostics.isNotEmpty()) {
                        diagnostics.append("=== ").append(input.fileName).append(" ===\n")
                        diagnostics.append(log.diagnostics)
                    }
                }
            }
        } finally {
            Locale.setDefault(previousLocale)
            Locale.setDefault(Locale.Category.DISPLAY, previousDisplayLocale)
            Locale.setDefault(Locale.Category.FORMAT, previousFormatLocale)
            TimeZone.setDefault(previousTimeZone)
        }

        val outputDirectory = projectCopy.resolve("output")
        if (Files.isDirectory(outputDirectory)) {
            for (output in list(outputDirectory)) {
                val name = output.fileName.toString()
                if (name.endsWith(".css")) {
                    val originalCss = source.resolve(name)
                    assertTrue(project + ": generated an unexpected CSS file " + name, Files.isRegularFile(originalCss))
                    compare(project + "/" + name, readGeneratedCss(originalCss), Files.readAllBytes(output), ArrayList(), true)
                } else {
                    generated[name] = Files.readAllBytes(output)
                }
            }
        }

        if (logs.succeeded) {
            val required = sortedSetOf<String>()
            for (input in files(projectCopy, ".json")) {
                val name = input.fileName.toString()
                // Match TimelineBuilder's identifier for the names used by these projects.
                val id = name.substring(0, name.length - ".json".length)
                required.add(id + ".html")
                required.add(id + ".svg")
            }
            if (generated.keys != required) {
                saveOutputs(actualDirectory, generated, logs.text())
                fail(project + ": generated files differ. Expected " + required + ", found " + generated.keys + ".\n" + diagnostics)
            }
        }

        if (!logs.succeeded) {
            // A project with errors writes no output; its snapshot is the readable problem report.
            generated[ERRORS] = problemReport(logs.text()).toByteArray(StandardCharsets.UTF_8)
        } else if (diagnostics.isNotEmpty()) {
            generated[DIAGNOSTICS] = diagnostics.toString().toByteArray(StandardCharsets.UTF_8)
        }
        saveOutputs(actualDirectory, generated, logs.text())

        if (update) {
            Files.createDirectories(snapshotDirectory)
            for (old in list(snapshotDirectory)) {
                val name = old.fileName.toString()
                if (name !in generated && isSnapshotName(name)) {
                    // Remove only files previously managed by this test.
                    Files.delete(old)
                }
            }
            for ((name, bytes) in generated) {
                Files.write(snapshotDirectory.resolve(name), bytes)
            }
        }

        val failures = ArrayList<String>()
        val stored = sortedMapOf<String, Path>()
        if (Files.isDirectory(snapshotDirectory)) {
            for (file in list(snapshotDirectory)) {
                stored[file.fileName.toString()] = file
            }
        }

        val names = sortedSetOf<String>()
        names.addAll(stored.keys)
        names.addAll(generated.keys)
        for (name in names) {
            val displayName = project + "/" + name
            val storedFile = stored[name]
            val generatedBytes = generated[name]
            if (storedFile == null) {
                if (name == DIAGNOSTICS) {
                    failures.add(displayName + ": generator reported errors:\n" + diagnostics)
                } else {
                    failures.add(
                        "Missing snapshot " + SNAPSHOTS.resolve(project).resolve(name) +
                            ". To create or regenerate snapshots, run: " + UPDATE_COMMAND,
                    )
                }
            } else if (generatedBytes == null) {
                failures.add(displayName + ": snapshot exists, but the generator did not produce this content")
            } else {
                compare(displayName, Files.readAllBytes(storedFile), generatedBytes, failures, false)
            }
        }

        if (failures.isNotEmpty()) {
            fail(
                failures.joinToString("\n") + "\nGenerated files are in " + actualDirectory +
                    ". If the change is intentional, regenerate snapshots with: " + UPDATE_COMMAND,
            )
        }
    }


    companion object {
        private val SOURCE: Path = Paths.get("src", "main", "resources")
        private val SNAPSHOTS: Path = Paths.get("src", "test", "resources", "snapshots")
        private val ACTUAL: Path = Paths.get("target", "timeline-snapshots")
        private const val UPDATE_PROPERTY = "timeline.snapshots.update"
        private const val UPDATE_COMMAND =
            "mvn test -Dtest=TimelineSnapshotTest -Dtimeline.snapshots.update=true"
        private const val DIAGNOSTICS = "diagnostics.txt"
        private const val ERRORS = "errors.txt"
        private const val INCOMPLETE_PROJECT = "America"
        private val PROJECTS = listOf("AncientNearEast", "AncientNearEastOld", "RomanEmpire", "WorldHistory", "YearZero")
        private val FIXED_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC)

        @Parameterized.Parameters(name = "{0}")
        @JvmStatic
        fun projects(): List<Array<Any>> = (PROJECTS + INCOMPLETE_PROJECT).map { arrayOf<Any>(it) }

        @BeforeClass
        @JvmStatic
        fun checkThatEveryProjectIsCovered() {
            val expected = (PROJECTS + INCOMPLETE_PROJECT).toSortedSet()
            val found = sortedSetOf<String>()
            for (directory in list(SOURCE)) {
                // The history directory contains shared historical data, not a timeline project.
                if (directory.fileName.toString() == "history") {
                    continue
                }
                if (Files.isDirectory(directory) && files(directory, ".json").isNotEmpty()) {
                    found.add(directory.fileName.toString())
                }
            }
            assertEquals(
                "Timeline project directories differ from the projects covered by this test",
                expected, found,
            )
        }

        private fun shouldUpdate(): Boolean {
            return when (val value = System.getProperty(UPDATE_PROPERTY)) {
                null, "false" -> false
                "true" -> true
                else -> throw IllegalArgumentException(UPDATE_PROPERTY + " must be true or false, but was: " + value)
            }
        }

        private fun generate(projectDirectory: Path, input: Path, temporaryRoot: Path): GenerationLog {
            val log = GenerationLog()
            val originalOut = System.out
            val originalErr = System.err
            val out = LineCapture(log::onStdout)
            val err = LineCapture(log::onStderr)
            PrintStream(out, true, StandardCharsets.UTF_8.name()).use { capturedOut ->
                PrintStream(err, true, StandardCharsets.UTF_8.name()).use { capturedErr ->
                    System.setOut(capturedOut)
                    System.setErr(capturedErr)
                    try {
                        val result = TimelineBuilder(projectDirectory.toFile(), input.toFile()).generateTimeline()
                        log.succeeded = log.succeeded && result.succeeded
                    } finally {
                        capturedOut.flush()
                        capturedErr.flush()
                        out.finish()
                        err.finish()
                        System.setOut(originalOut)
                        System.setErr(originalErr)
                    }
                }
            }
            log.normalize(temporaryRoot)
            return log
        }

        private fun readGeneratedCss(css: Path): ByteArray {
            // The generator writes every CSS line followed by a newline.
            val result = StringBuilder()
            for (line in Files.readAllLines(css, StandardCharsets.UTF_8)) {
                result.append(line).append('\n')
            }
            return result.toString().toByteArray(StandardCharsets.UTF_8)
        }

        private fun saveOutputs(directory: Path, generated: Map<String, ByteArray>, logs: String) {
            val output = directory.resolve("output")
            Files.createDirectories(output)
            for (old in list(output)) {
                Files.delete(old)
            }
            for ((name, bytes) in generated) {
                Files.write(output.resolve(name), bytes)
            }
            Files.write(directory.resolve("generation.log"), logs.toByteArray(StandardCharsets.UTF_8))
        }

        private fun compare(
            name: String,
            expectedBytes: ByteArray,
            actualBytes: ByteArray,
            failures: MutableList<String>,
            failImmediately: Boolean,
        ) {
            if (expectedBytes.contentEquals(actualBytes)) {
                return
            }
            val expected = lines(String(expectedBytes, StandardCharsets.UTF_8))
            val actual = lines(String(actualBytes, StandardCharsets.UTF_8))
            var line = 0
            while (line < expected.size && line < actual.size && expected[line] == actual[line]) {
                line++
            }
            val expectedLine = expected.getOrNull(line)
            val actualLine = actual.getOrNull(line)
            val left = expectedLine ?: ""
            val right = actualLine ?: ""
            var column = 0
            while (column < left.length && column < right.length && left[column] == right[column]) {
                column++
            }
            val message = name + ": first difference at line " + (line + 1) + ", column " + (column + 1) +
                "\n  expected: " + excerpt(expectedLine, column) +
                "\n  actual:   " + excerpt(actualLine, column)
            if (failImmediately) {
                fail(message)
            }
            failures.add(message)
        }

        /** The ERROR, WARNING and FAILED lines of a generation log, in the order they were printed. */
        private fun problemReport(logs: String): String {
            val lines = logs.split("\n").filter {
                it.startsWith("ERROR ") || it.startsWith("WARNING ") || it.startsWith("FAILED ")
            }
            return lines.joinToString("") { it + "\n" }
        }

        /** Splits text into lines while retaining line endings, so the comparison remains exact. */
        private fun lines(text: String): List<String> {
            val result = ArrayList<String>()
            var start = 0
            while (start < text.length) {
                val end = text.indexOf('\n', start)
                val next = if (end < 0) text.length else end + 1
                result.add(text.substring(start, next))
                start = next
            }
            return result
        }

        private fun excerpt(line: String?, column: Int): String {
            if (line == null) {
                return "<end of file>"
            }
            val start = Math.max(0, column - 60)
            val end = Math.min(line.length, column + 100)
            val excerpt = line.substring(start, end)
                .replace("\\", "\\\\")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\t", "\\t")
            return (if (start > 0) "..." else "") + excerpt + (if (end < line.length) "..." else "")
        }

        private fun isSnapshotName(name: String): Boolean =
            name.endsWith(".svg") || name.endsWith(".html") || name == DIAGNOSTICS || name == ERRORS

        private fun files(directory: Path, vararg extensions: String): List<Path> =
            list(directory)
                .filter { Files.isRegularFile(it) }
                .filter { path -> extensions.any { path.fileName.toString().endsWith(it) } }

        private fun list(directory: Path): List<Path> =
            Files.list(directory).use { stream -> stream.sorted().collect(java.util.stream.Collectors.toList()) }
    }

    /** Collects console output and summarizes errors, including those the generator catches. */
    private class GenerationLog {
        fun appendLog(text: String) { logText.append(text) }
        fun text(): String = logText.toString()

        private val stdout = StringBuilder()
        private val stderr = StringBuilder()
        val diagnostics = StringBuilder()
        var succeeded = true
        private val logText = StringBuilder()
        private var channel: String? = null
        private var resource: String? = null
        private var dynasty: String? = null
        private var person: String? = null
        private var background: String? = null
        private var inErrorGroup = false
        private var recordedFrame = false

        fun onStdout(line: String) {
            stdout.append(line).append('\n')
            // Subsequent generation progress separates independent diagnostic groups.
            inErrorGroup = false
            val text = line.trim()
            when {
                text.startsWith("adding channel ") -> {
                    channel = text.substring("adding channel ".length)
                    resource = null
                    dynasty = null
                    person = null
                    background = null
                }
                text.startsWith("processing resource ") -> {
                    resource = text.substring("processing resource ".length)
                    dynasty = null
                    person = null
                    background = null
                }
                text.startsWith("adding dynasty ") -> {
                    dynasty = text.substring("adding dynasty ".length)
                    person = null
                }
                text.startsWith("adding lifetime ") -> {
                    person = text.substring("adding lifetime ".length)
                }
                text.startsWith("adding backgroundEvent ") -> {
                    background = text.substring("adding backgroundEvent ".length)
                }
            }
        }

        fun onStderr(line: String) {
            stderr.append(line).append('\n')
            val text = line.trim()
            if (text.startsWith("at ")) {
                if (!recordedFrame && text.startsWith("at com.tdn.")) {
                    val location = text.indexOf('(')
                    diagnostics.append("  ")
                        .append(if (location < 0) text else text.substring(0, location))
                        .append('\n')
                    recordedFrame = true
                }
                return
            }
            if (text.matches(Regex("\\.\\.\\. \\d+ more"))) {
                return
            }

            val startsGroup = !inErrorGroup ||
                text.startsWith("Caught exception processing channel ") ||
                text.startsWith("No height for importance ") ||
                text.startsWith("No y offset for importance ") ||
                text.startsWith("No x offset for importance ")
            if (startsGroup) {
                val context = ArrayList<String>()
                addContext(context, "channel", channel)
                addContext(context, "resource", resource?.let { "history/" + it + ".json" })
                addContext(context, "dynasty", dynasty)
                addContext(context, "last person", person)
                addContext(context, "last background event", background)
                if (context.isNotEmpty()) {
                    diagnostics.append(context.joinToString("; ")).append('\n')
                }
                inErrorGroup = true
            }
            diagnostics.append(line).append('\n')
            if (startsGroup || text.startsWith("Caused by:")) {
                recordedFrame = false
            }
        }

        private fun addContext(context: MutableList<String>, label: String, value: String?) {
            if (value != null) {
                context.add(label + "=" + value)
            }
        }

        fun normalize(temporaryRoot: Path) {
            for (text in listOf(stdout, stderr, diagnostics)) {
                var value = text.toString()
                value = value.replace(temporaryRoot.toRealPath().toString(), "<temporary>")
                value = value.replace(temporaryRoot.toAbsolutePath().toString(), "<temporary>")
                value = value.replace(Regex("(\\b(?:[\\w$]+\\.)+[\\w$]+)@[0-9a-fA-F]+\\b"), "$1")
                text.setLength(0)
                text.append(value)
            }
        }

        fun fullLog(): String = stdout.toString() + "\n=== stderr ===\n" + stderr.toString()
    }

    /** Emits complete lines as they are written, preserving the ordering of stdout and stderr. */
    private class LineCapture(private val consumer: (String) -> Unit) : OutputStream() {
        private val buffer = ByteArrayOutputStream()

        @Synchronized
        override fun write(value: Int) {
            if (value == '\n'.code) {
                emit()
            } else {
                buffer.write(value)
            }
        }

        @Synchronized
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            for (i in offset until offset + length) {
                write(bytes[i].toInt())
            }
        }

        @Synchronized
        fun finish() {
            if (buffer.size() > 0) {
                emit()
            }
        }

        private fun emit() {
            var line = String(buffer.toByteArray(), StandardCharsets.UTF_8)
            buffer.reset()
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length - 1)
            }
            consumer(line)
        }
    }
}
