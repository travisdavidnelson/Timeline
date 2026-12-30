package com.tdn.timeline

import com.tdn.timeline.svg.TimelineSvgBuilder
import com.tdn.util.FileUtilities
import com.tdn.util.ModelBuilder
import java.io.File
import java.io.FileWriter

/** Generates the CSS, HTML and SVG output for one timeline file. */
class TimelineBuilder(private val projectRoot: File, private val inputFile: File) {

    private val id: String = timelineId(inputFile)

    /**
     * Generates the output files and returns the timeline that was read.
     * Errors are printed and the timeline read so far is returned, which may be null.
     */
    fun generateTimeline(): Timeline? {
        val startTime = System.currentTimeMillis()
        println("Generating timeline {} from {}$id from $inputFile")
        var timeline: Timeline? = null
        try {
            timeline = ModelBuilder<Timeline>().deserialize(Timeline::class.java, inputFile)
            if (timeline != null) {
                timeline.id = id
                println(timeline)
                val cssContents = FileUtilities.getFileContents(File(projectRoot, "$id.css"))
                val svgBuilder = TimelineSvgBuilder(timeline, cssContents)
                val outputFolder = File(projectRoot, "output")
                if (!outputFolder.exists()) {
                    outputFolder.mkdirs()
                }
                // Java evaluates the content argument after printing "Writing ...", so the SVG is drawn
                // after its message is printed. Keep that order.
                val cssFile = File(outputFolder, "$id.css")
                println("Writing CSS file $cssFile")
                write(cssFile, cssContents)
                val htmlFile = File(outputFolder, "$id.html")
                println("Writing HTML file $htmlFile")
                write(htmlFile, svgBuilder.toHTML())
                val svgFile = File(outputFolder, "$id.svg")
                println("Writing SVG file $svgFile")
                write(svgFile, svgBuilder.toSVG())
            } else {
                System.err.println("Parsed Timeline for input file ${inputFile.absolutePath} is null.")
            }
            println("Done generating timeline $id")
        } catch (e: Exception) {
            e.printStackTrace()
        }
        println("Time elapsed: ${(System.currentTimeMillis() - startTime) / 1000.0} seconds")
        return timeline
    }

    private fun write(file: File, contents: String) {
        FileWriter(file).use { it.append(contents) }
    }

    companion object {
        /** The file name without its extension, which names the project and its output files. */
        private fun timelineId(inputFile: File): String =
            inputFile.absolutePath.split(".")[0].substringAfterLast(File.separator)
    }
}
