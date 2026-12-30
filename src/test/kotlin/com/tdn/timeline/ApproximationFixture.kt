package com.tdn.timeline

import com.tdn.timeline.validation.ProjectValidator
import com.tdn.timeline.validation.ValidationResult
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.net.URLClassLoader
import javax.xml.parsers.DocumentBuilderFactory

/** Builds approximation projects entirely inside a temporary folder, including their history. */
internal class ApproximationFixture(private val folder: TemporaryFolder) {

    fun <T> withProject(
        people: String = "",
        events: String = "",
        defaultDuration: String? = null,
        action: (File) -> T,
    ): T {
        val root = folder.newFolder()
        val dir = File(root, "Approx").apply { mkdirs() }
        val classpath = File(root, "classpath")
        File(classpath, "history").mkdirs()
        File(classpath, "history/approx-test.json").writeText(
            """{"name":"H","dynastyGroups":[{"name":"G","dynasties":[{"name":"D","people":[""" +
                people + """]}]}]}""",
        )
        val extra = if (defaultDuration == null) "" else ""","approximateDuration":""" + defaultDuration
        val channels = if (people.isBlank()) "" else """"channels":[{"name":"C","resources":"approx-test"}],"""
        File(dir, "Approx.json").writeText(
            """{"name":"T","timespan":{"start":"1","end":"120"},""" + channels +
                """"backgroundEvents":[""" + events + """],
                "config":{
                  "defaultPersonStyle":"human","pixelsPerYear":10,"heightInPixels":600,
                  "xStart":50,"yTimelineStart":20,"majorTickHalfLength":7,"minorTickHalfLength":5,
                  "tickHalfLength":6,"dynastyStart":25,"dynastyBackgroundTitleOffset":10,
                  "dynastyDiff":25,"lifetimeYDiff":5,"fateWidth":5,"channelXOffset":30,"channelYOffset":10,
                  "approximateYearBackgroundAdjustment":2,"approximateYearPersonAdjustment":2,
                  "approximateYearTitleAdjustment":2,"majorTickYears":10,"minorTickYears":1,
                  "importanceHeights":{"major":30},
                  "importanceYOffsets":{"major":20},
                  "importanceXOffsets":{"major":5}
                  """ + extra + "}}",
        )
        File(dir, "Approx.css").writeText(".human {fill:gold}\n.era {fill:gold}\n")
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        return URLClassLoader(arrayOf(classpath.toURI().toURL()), previous).use { loader ->
            thread.contextClassLoader = loader
            try {
                var result: Result<T>? = null
                captureOutput { result = runCatching { action(dir) } }
                checkNotNull(result).getOrThrow()
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    fun validate(people: String = "", events: String = "", defaultDuration: String? = null): ValidationResult =
        withProject(people, events, defaultDuration) { dir ->
            ProjectValidator(dir, File(dir, "Approx.json")).validate()
        }

    fun draw(people: String = "", events: String = "", defaultDuration: String? = null): Drawing =
        withProject(people, events, defaultDuration) { dir ->
            val result = TimelineBuilder(dir, File(dir, "Approx.json")).generateTimeline()
            check(result.succeeded) {
                "Generation failed: " + result.errors.joinToString { it.format() } + " " + (result.failure ?: "")
            }
            Drawing(File(dir, "output/Approx.svg").readText())
        }

    data class Stop(val x: Double, val opacity: Double)
    data class Bar(val x: Int, val width: Int, val mask: String?) {
        val right: Int get() = x + width
    }

    class Drawing(val svg: String) {
        private val elements: List<Element> = run {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(svg.byteInputStream())
            val nodes = document.getElementsByTagName("*")
            (0 until nodes.length).map { nodes.item(it) as Element }
        }

        fun bar(id: String): Bar {
            val e = elements.firstOrNull { it.tagName == "rect" && it.getAttribute("id") == id && it.getAttribute("class") != "footprint" }
                ?: error("No bar named $id")
            return barOf(e)
        }

        fun styledBar(style: String): Bar {
            val e = elements.firstOrNull { it.tagName == "rect" && it.getAttribute("class") == style }
                ?: error("No bar with style $style")
            return barOf(e)
        }

        private fun barOf(e: Element) = Bar(
            e.getAttribute("x").toInt(),
            e.getAttribute("width").toInt(),
            e.getAttribute("mask").removePrefix("url(#").removeSuffix(")").ifEmpty { null },
        )

        fun labelX(name: String): Int {
            val e = elements.firstOrNull { it.tagName == "text" && it.textContent == name.uppercase() }
                ?: error("No label named $name")
            return e.getAttribute("x").toInt()
        }

        /** Gradient stops in timeline pixel coordinates. */
        fun stops(id: String): List<Stop> = stops(bar(id))

        fun stops(bar: Bar): List<Stop> {
            val mask = checkNotNull(bar.mask) { "Bar has no mask" }
            val gradientId = mask.removeSuffix("mask")
            val gradient = elements.firstOrNull { it.tagName == "linearGradient" && it.getAttribute("id") == gradientId }
                ?: error("No custom gradient for $mask")
            val x1 = gradient.getAttribute("x1").toDouble()
            val x2 = gradient.getAttribute("x2").toDouble()
            check(x2 > x1) { "Inverted gradient" }
            val nodes = gradient.getElementsByTagName("stop")
            return (0 until nodes.length).map {
                val e = nodes.item(it) as Element
                Stop(x1 + (x2 - x1) * e.getAttribute("offset").toDouble(), e.getAttribute("stop-opacity").toDouble())
            }
        }

        fun opacity(id: String, x: Double): Double {
            val stops = stops(id)
            if (x <= stops.first().x) return stops.first().opacity
            for ((a, b) in stops.zipWithNext()) {
                if (x <= b.x) {
                    if (b.x == a.x) return b.opacity
                    return a.opacity + (b.opacity - a.opacity) * (x - a.x) / (b.x - a.x)
                }
            }
            return stops.last().opacity
        }
    }
}
