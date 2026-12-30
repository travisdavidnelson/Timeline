package com.tdn.timeline

import com.tdn.timeline.util.TimelineClock
import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.ValidationResult
import org.junit.Assert.assertTrue
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.net.URLClassLoader
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Builds small timeline projects in a temporary folder, with their history files on a
 * temporary classpath, and validates or generates them.
 *
 * Every project uses [CONFIG], a small layout with the importance levels major, semimajor and minor.
 */
class ProjectFixture(private val folder: TemporaryFolder) {

    /** A project folder and the classpath folder that holds its history files. */
    class Project(val dir: File, val classpath: File)

    /** The parsed SVG of a generated timeline, with helpers for finding bars and labels. */
    class Svg(val text: String) {
        val elements: List<Element> = run {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream())
            val nodes = document.getElementsByTagName("*")
            (0 until nodes.length).map { nodes.item(it) as Element }
        }

        fun texts(): List<Element> = elements.filter { it.tagName == "text" }
        fun rects(): List<Element> = elements.filter { it.tagName == "rect" }
        fun lines(): List<Element> = elements.filter { it.tagName == "line" }

        /** The label with exactly this text. */
        fun text(label: String): Element = texts().first { it.textContent == label }

        fun hasText(label: String): Boolean = texts().any { it.textContent == label }

        /** The bar or band with this id, not its footprint. */
        fun bar(id: String): Element = rects().first { it.getAttribute("id") == id && it.getAttribute("class") != "footprint" }

        fun hasBar(id: String): Boolean = rects().any { it.getAttribute("id") == id }

        fun y(label: String): Int = text(label).getAttribute("y").toInt()
        fun x(label: String): Int = text(label).getAttribute("x").toInt()
        fun barY(id: String): Int = bar(id).getAttribute("y").toInt()
        fun barX(id: String): Int = bar(id).getAttribute("x").toInt()
        fun barWidth(id: String): Int = bar(id).getAttribute("width").toInt()
    }

    /** A timeline file named Proj, spanning years 1 to 120 unless [timespan] says otherwise. */
    fun timeline(body: String, timespan: String = """{"start": "1", "end": "120"}""", extraConfig: String = ""): String {
        val config = if (extraConfig.isEmpty()) CONFIG else CONFIG.trimEnd().removeSuffix("}") + ", $extraConfig}"
        return """{"name": "T", "timespan": $timespan, "config": $config, $body}"""
    }

    fun project(
        json: String,
        resources: Map<String, String> = emptyMap(),
        css: String = DEFAULT_CSS,
    ): Project {
        val root = folder.newFolder()
        val dir = File(root, "Proj").apply { mkdirs() }
        val classpath = File(root, "cp")
        File(classpath, "history").mkdirs()
        for ((name, content) in resources) File(classpath, "history/$name.json").writeText(content)
        File(dir, "Proj.json").writeText(json)
        File(dir, "Proj.css").writeText(css)
        return Project(dir, classpath)
    }

    fun <T> onClasspath(classpath: File, block: () -> T): T {
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        return URLClassLoader(arrayOf(classpath.toURI().toURL()), previous).use { loader ->
            thread.contextClassLoader = loader
            try {
                block()
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    fun validate(json: String, resources: Map<String, String> = emptyMap()): ValidationResult {
        val project = project(json, resources)
        return onClasspath(project.classpath) { ProjectValidator(project.dir, File(project.dir, "Proj.json")).validate() }
    }

    /** Generates the project with a fixed clock and returns its SVG. Fails the test if generation fails. */
    fun generate(json: String, resources: Map<String, String> = emptyMap(), css: String = DEFAULT_CSS): Svg {
        val project = project(json, resources, css)
        return onClasspath(project.classpath) {
            lateinit var result: GenerationResult
            TimelineClock.useClock(FIXED_CLOCK).use {
                captureOutput { result = TimelineBuilder(project.dir, File(project.dir, "Proj.json")).generateTimeline() }
            }
            assertTrue(
                "Generation failed: " + result.problems.map { it.format() } + " " + (result.failure ?: ""),
                result.succeeded,
            )
            Svg(File(project.dir, "output/Proj.svg").readText())
        }
    }

    companion object {
        val FIXED_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC)

        const val DEFAULT_CSS = ".human {fill:gold}\n.era {fill:lightblue}\n.reign {fill:purple}\n.battle {fill:red}\n"

        const val CONFIG = """{
          "defaultPersonStyle": "human", "pixelsPerYear": 10, "heightInPixels": 900,
          "xStart": 50, "yTimelineStart": 20, "majorTickHalfLength": 7, "minorTickHalfLength": 5,
          "tickHalfLength": 6, "dynastyStart": 25, "dynastyBackgroundTitleOffset": 10,
          "dynastyDiff": 25, "lifetimeYDiff": 5, "fateWidth": 5, "channelXOffset": 30, "channelYOffset": 10,
          "approximateYearBackgroundAdjustment": 2, "approximateYearPersonAdjustment": 2,
          "approximateYearTitleAdjustment": 2, "majorTickYears": 10, "minorTickYears": 1,
          "importanceHeights": {"major": 30, "semimajor": 20, "minor": 10},
          "importanceYOffsets": {"major": 20, "semimajor": 15, "minor": 8},
          "importanceXOffsets": {"major": 5, "semimajor": 3, "minor": 2}
        }"""

        fun messages(result: ValidationResult): List<String> = result.problems.map { it.format() }

        /** Asserts that some problem message contains every one of [parts]. */
        fun assertProblem(result: ValidationResult, vararg parts: String) {
            val all = messages(result)
            assertTrue("Expected a problem containing " + parts.toList() + " in " + all, all.any { m -> parts.all { m.contains(it) } })
        }

        /** Asserts that no problem message contains [part]. */
        fun assertNoProblem(result: ValidationResult, part: String) {
            val all = messages(result)
            assertTrue("Expected no problem containing \"$part\" in $all", all.none { it.contains(part) })
        }
    }
}
