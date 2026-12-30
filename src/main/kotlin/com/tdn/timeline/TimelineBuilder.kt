package com.tdn.timeline

import com.tdn.timeline.svg.TimelineSvgBuilder
import com.tdn.timeline.validation.Problem
import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.Severity
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The outcome of generating one timeline file. */
class GenerationResult(
    val project: String,
    val problems: List<Problem>,
    /** The timeline that was read, or null if the file could not be read. */
    val timeline: TimelineItem?,
    /** True if the output files were written. */
    val written: Boolean,
    /** An unexpected program error, kept with its stack trace. */
    val failure: Throwable? = null,
) {
    val errors: List<Problem> get() = problems.filter { it.severity == Severity.ERROR }
    val warnings: List<Problem> get() = problems.filter { it.severity == Severity.WARNING }
    val succeeded: Boolean get() = written && failure == null
}

/**
 * Generates the CSS, HTML and SVG output for one timeline file.
 *
 * The project is validated first. If there are any errors, nothing is written and existing
 * output files are left as they are. Otherwise all three outputs are built in memory and
 * then written, each through a temporary file that replaces the old one in one step.
 */
class TimelineBuilder(
    private val projectRoot: File,
    private val inputFile: File,
    private val historyFolder: File = File(projectRoot.absoluteFile.parentFile, "history"),
) {

    private val id: String = timelineId(inputFile)

    fun generateTimeline(): GenerationResult {
        val startTime = System.currentTimeMillis()
        println("Generating timeline $id from $inputFile")
        val result = try {
            generate()
        } catch (e: Exception) {
            GenerationResult(id, emptyList(), null, false, e)
        }
        report(result)
        println("Time elapsed: ${(System.currentTimeMillis() - startTime) / 1000.0} seconds")
        return result
    }

    private fun generate(): GenerationResult {
        val validation = ProjectValidator(projectRoot, inputFile, historyFolder = historyFolder).validate()
        val project = validation.project
            ?: return GenerationResult(id, validation.problems, validation.timeline, false)
        val timeline = project.timeline
        println(timeline)

        val svgBuilder = TimelineSvgBuilder(timeline, project.cssContents)
        val html = svgBuilder.toHTML()
        val svg = svgBuilder.toSVG()

        val outputFolder = File(projectRoot, "output")
        if (!outputFolder.exists() && !outputFolder.mkdirs()) {
            throw IOException("Could not create output folder $outputFolder")
        }
        writeSafely(File(outputFolder, "$id.css"), project.cssContents, "CSS")
        writeSafely(File(outputFolder, "$id.html"), html, "HTML")
        writeSafely(File(outputFolder, "$id.svg"), svg, "SVG")
        return GenerationResult(id, validation.problems, timeline, true)
    }

    private fun report(result: GenerationResult) {
        for (problem in result.problems) {
            val line = problem.format()
            if (problem.severity == Severity.ERROR) System.err.println(line) else println(line)
        }
        val failure = result.failure
        if (failure != null) {
            System.err.println("ERROR $id: unexpected program error: $failure")
            failure.printStackTrace()
        }
        val errors = result.errors.size
        val warnings = result.warnings.size
        if (result.succeeded) {
            println("Done generating timeline $id: " + count(errors, "error") + ", " + count(warnings, "warning"))
        } else {
            System.err.println("FAILED timeline $id: " + count(errors, "error") + ", " + count(warnings, "warning") + "; no output written")
        }
    }

    private fun count(n: Int, word: String): String = n.toString() + " " + word + if (n == 1) "" else "s"

    private fun writeSafely(file: File, contents: String, kind: String) {
        println("Writing $kind file $file")
        val temporary = File.createTempFile(file.name, ".tmp", file.parentFile)
        try {
            temporary.writeText(contents)
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
    }

    companion object {
        /** The file name without its extension, which names the project and its output files. */
        fun timelineId(inputFile: File): String =
            inputFile.absolutePath.split(".")[0].substringAfterLast(File.separator)
    }
}
