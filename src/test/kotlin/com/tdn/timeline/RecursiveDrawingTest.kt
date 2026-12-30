package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import java.net.URLClassLoader
import javax.xml.parsers.DocumentBuilderFactory

class RecursiveDrawingTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val baseConfig = """
        "config": {
          "defaultPersonStyle": "human", "pixelsPerYear": 10, "heightInPixels": 900,
          "xStart": 50, "yTimelineStart": 20, "majorTickHalfLength": 7, "minorTickHalfLength": 5,
          "tickHalfLength": 6, "dynastyStart": 25, "dynastyBackgroundTitleOffset": 10,
          "dynastyDiff": 25, "lifetimeYDiff": 5, "fateWidth": 5, "channelXOffset": 30, "channelYOffset": 10,
          "approximateYearBackgroundAdjustment": 2, "approximateYearPersonAdjustment": 2,
          "approximateYearTitleAdjustment": 2, "majorTickYears": 10, "minorTickYears": 1,
          "importanceHeights": {"major": 30, "semimajor": 20, "minor": 10},
          "importanceYOffsets": {"major": 20, "semimajor": 15, "minor": 8},
          "importanceXOffsets": {"major": 5, "semimajor": 3, "minor": 2}
        }
    """

    private fun generate(
        timelineJson: String,
        resources: Map<String, String> = emptyMap(),
        css: String = ".human {fill:gold}\n.era {fill:lightblue}\n.reign {fill:purple}\n.battle {fill:red}\n",
    ): SvgDoc {
        val root = folder.newFolder()
        val dir = File(root, "Rec").apply { mkdirs() }
        val cp = File(root, "cp")
        File(cp, "history").mkdirs()
        for ((name, content) in resources) {
            File(cp, "history/$name.json").writeText(content)
        }
        File(dir, "Rec.json").writeText(timelineJson)
        File(dir, "Rec.css").writeText(css)
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        return URLClassLoader(arrayOf(cp.toURI().toURL()), previous).use { loader ->
            thread.contextClassLoader = loader
            try {
                lateinit var result: GenerationResult
                captureOutput { result = TimelineBuilder(dir, File(dir, "Rec.json")).generateTimeline() }
                check(result.succeeded) {
                    "Generation failed: " + result.errors.joinToString { it.format() } + " " + (result.failure ?: "")
                }
                SvgDoc(File(dir, "output/Rec.svg").readText())
            } finally {
                thread.contextClassLoader = previous
            }
        }
    }

    private fun timeline(body: String, extraConfig: String = ""): String {
        val cfg = if (extraConfig.isEmpty()) baseConfig else baseConfig.replace("""{"major": 5, "semimajor": 3, "minor": 2}""", """{"major": 5, "semimajor": 3, "minor": 2}, $extraConfig""")
        return """{"name": "Rec", "timespan": {"start": "1", "end": "120"}, $cfg, $body}"""
    }

    class SvgDoc(val svg: String) {
        val elements: List<Element> = run {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
            val nodes = doc.getElementsByTagName("*")
            (0 until nodes.length).map { nodes.item(it) as Element }
        }

        fun texts(): List<Element> = elements.filter { it.tagName == "text" }
        fun rects(): List<Element> = elements.filter { it.tagName == "rect" }
        fun text(label: String): Element = texts().first { it.textContent == label }
        fun bar(id: String): Element = rects().first { it.getAttribute("id") == id && it.getAttribute("class") != "footprint" }
    }

    @Test
    fun drawsFourHeadingLevelsWithFallbackCssOnlyWhenUndefined() {
        val json = timeline(
            """"children": [
                {"name": "Section One", "draw": "section", "children": [
                    {"name": "Level One", "children": [
                        {"name": "Hidden Wrapper", "draw": "group", "children": [
                            {"name": "Level Two", "children": [
                                {"name": "Level Three", "children": [
                                    {"name": "Level Four", "children": [
                                        {"name": "Deep Bar", "importance": "major", "timespan": {"start": "20", "end": "60"}}
                                    ]}
                                ]}
                            ]}
                        ]}
                    ]}
                ]}
            ]""",
        )
        val doc = generate(json)
        assertEquals("channel", doc.text("SECTION ONE").getAttribute("class"))
        assertEquals("dynasty", doc.text("LEVEL ONE").getAttribute("class"))
        assertEquals("heading-2", doc.text("LEVEL TWO").getAttribute("class"))
        assertEquals("heading-3", doc.text("LEVEL THREE").getAttribute("class"))
        assertEquals("heading-4", doc.text("LEVEL FOUR").getAttribute("class"))
        assertTrue(doc.texts().none { it.textContent == "HIDDEN WRAPPER" })
        // Fallback CSS emitted for heading-2..4
        assertTrue(doc.svg.contains(".heading-2 {"))
        assertTrue(doc.svg.contains(".heading-3 {"))
        assertTrue(doc.svg.contains(".heading-4 {"))

        // When CSS defines .heading-2, fallback skips .heading-2
        val customCss = ".human {fill:gold}\n.heading-2 {font-size: 16px; fill: navy;}\n"
        val customDoc = generate(json, css = customCss)
        assertEquals(1, Regex("""\.heading-2\b""").findAll(customDoc.svg).count())
        assertTrue(customDoc.svg.contains(".heading-3 {"))
    }

    @Test
    fun drawsNestedOverlaysInOrderOnSameRowAndInferredBarDates() {
        val doc = generate(
            timeline(
                """"children": [
                    {"name": "Group A", "children": [
                        {"name": "Ruler A", "draw": "bar", "importance": "major", "children": [
                            {"name": "Reign", "style": "reign", "timespan": {"start": "20", "end": "70", "startApproximate": "5y"}, "children": [
                                {"name": "Decisive Event", "style": "battle", "timespan": {"start": "40", "end": "45"}}
                            ]}
                        ]}
                    ]}
                ]""",
            ),
        )
        val bar = doc.bar("Ruler_A")
        val barY = bar.getAttribute("y").toInt()
        val barH = bar.getAttribute("height").toInt()
        assertEquals(30, barH)

        val reignRect = doc.rects().first { it.getAttribute("class") == "reign" }
        val battleRect = doc.rects().first { it.getAttribute("class") == "battle" }
        assertEquals(barY, reignRect.getAttribute("y").toInt())
        assertEquals(barH, reignRect.getAttribute("height").toInt())
        assertEquals(barY, battleRect.getAttribute("y").toInt())
        assertEquals(barH, battleRect.getAttribute("height").toInt())

        // Battle drawn after Reign (on top of it), and Ruler label drawn after Battle
        val reignIdx = doc.svg.indexOf("class=\"reign\"")
        val battleIdx = doc.svg.indexOf("class=\"battle\"")
        val labelIdx = doc.svg.indexOf(">RULER A</text>")
        assertTrue(reignIdx < battleIdx)
        assertTrue(battleIdx < labelIdx)
        // Duration approximation worked on nested overlay
        assertTrue(reignRect.getAttribute("mask").startsWith("url(#approxFade"))
    }

    @Test
    fun backgroundBandCoversNestedGroupsAndOuterSitsBehindInner() {
        val doc = generate(
            timeline(
                """"children": [
                    {"name": "Outer Group",
                     "backgroundEvents": [{"name": "Outer Band", "style": "era", "timespan": {"start": "10", "end": "100", "startApproximate": "5y"}}],
                     "children": [
                        {"name": "Inner Group",
                         "backgroundEvents": [{"name": "Inner Band", "style": "reign", "timespan": {"start": "30", "end": "70"}}],
                         "children": [
                            {"name": "Bar One", "importance": "major", "timespan": {"start": "20", "end": "50"}},
                            {"name": "Bar Two", "importance": "major", "timespan": {"start": "50", "end": "80"}}
                         ]}
                     ]}
                ]""",
            ),
        )
        val outerBand = doc.bar("Outer_Band")
        val innerBand = doc.bar("Inner_Band")
        val barOne = doc.bar("Bar_One")
        val barTwo = doc.bar("Bar_Two")

        val outerTop = outerBand.getAttribute("y").toInt()
        val outerBottom = outerTop + outerBand.getAttribute("height").toInt()
        val barOneTop = barOne.getAttribute("y").toInt()
        val barTwoBottom = barTwo.getAttribute("y").toInt() + barTwo.getAttribute("height").toInt()
        assertTrue(outerTop < barOneTop)
        assertTrue(outerBottom > barTwoBottom)
        // Outer band appears before inner band in SVG so outer sits behind inner
        assertTrue(doc.svg.indexOf("id=\"Outer_Band\"") < doc.svg.indexOf("id=\"Inner_Band\""))
        // Duration approximation worked on background band
        assertTrue(outerBand.getAttribute("mask").startsWith("url(#approxFade"))
    }

    @Test
    fun supportsAlignStartAndMixedOldNewReferencesBothWays() {
        val legacyHistory = """
            {"name": "OldHist", "backgroundEvents": [{"name": "OldEra", "style": "era", "timespan": {"start": "10", "end": "90"}}],
             "dynastyGroups": [{"name": "OldGroup", "dynasties": [{"name": "OldDyn", "people": [
               {"name": "OldPerson", "importance": "major", "timespan": {"start": "20", "end": "50"}}
             ]}]}]}
        """
        val newHistory = """
            {"name": "NewHist", "children": [
                {"name": "NewHead", "children": [
                    {"name": "NewBar", "importance": "major", "timespan": {"start": "30", "end": "60"}},
                    {"name": "AlignedBar", "importance": "major", "align": "start", "timespan": {"start": "65", "end": "95"}}
                ]}
            ]}
        """

        // New timeline -> old history
        val newToOld = generate(
            timeline(""""children": [{"name": "Mixed Section", "draw": "section", "resources": "old-hist"}]"""),
            mapOf("old-hist" to legacyHistory),
        )
        assertNotNull(newToOld.bar("OldPerson"))
        assertNotNull(newToOld.bar("OldEra"))
        assertEquals("dynasty", newToOld.text("OLDDYN").getAttribute("class"))

        // Old timeline -> new history
        val oldToNew = generate(
            timeline(""""channels": [{"name": "Legacy Channel", "resources": "new-hist"}]"""),
            mapOf("new-hist" to newHistory),
        )
        val firstBar = oldToNew.bar("NewBar")
        val alignedBar = oldToNew.bar("AlignedBar")
        assertEquals(firstBar.getAttribute("y"), alignedBar.getAttribute("y"))
        assertEquals("dynasty", oldToNew.text("NEWHEAD").getAttribute("class"))
    }

    @Test
    fun legacyFileAndConvertedRecursiveEquivalentDrawMatchingItems() {
        val legacy = """
            {"name": "H", "backgroundEvents": [],
             "dynastyGroups": [{"name": "Kingdom", "dynasties": [{"name": "Kingdom",
               "backgroundEvents": [{"name": "Era", "style": "era", "timespan": {"start": "20", "end": "80"}}],
               "people": [
                 {"name": "Alpha", "importance": "major", "timespan": {"start": "20", "end": "60"},
                  "titles": [{"name": "reign", "timespan": {"start": "30", "end": "55"}}],
                  "foregroundEvents": [{"name": "Clash", "style": "battle", "timespan": {"start": "40", "duration": "1y"}}]},
                 {"name": "Beta", "importance": "semimajor", "timespan": {"start": "50", "end": "80"}}
               ]}]}]}
        """
        val recursive = """
            {"name": "H", "children": [
              {"name": "Kingdom",
               "backgroundEvents": [{"name": "Era", "style": "era", "timespan": {"start": "20", "end": "80"}}],
               "children": [
                 {"name": "Alpha", "importance": "major", "timespan": {"start": "20", "end": "60"},
                  "children": [
                    {"name": "reign", "style": "reign", "timespan": {"start": "30", "end": "55"}},
                    {"name": "Clash", "style": "battle", "timespan": {"start": "40", "duration": "1y"}}
                  ]},
                 {"name": "Beta", "importance": "semimajor", "timespan": {"start": "50", "end": "80"}}
               ]}
            ]}
        """
        val oldDoc = generate(timeline(""""channels": [{"name": "Sec", "resources": "h"}]"""), mapOf("h" to legacy))
        val newDoc = generate(timeline(""""children": [{"name": "Sec", "draw": "section", "resources": "h"}]"""), mapOf("h" to recursive))

        for (id in listOf("Alpha", "Beta", "Era")) {
            val a = oldDoc.bar(id)
            val b = newDoc.bar(id)
            assertEquals("x for $id", a.getAttribute("x"), b.getAttribute("x"))
            assertEquals("y for $id", a.getAttribute("y"), b.getAttribute("y"))
            assertEquals("width for $id", a.getAttribute("width"), b.getAttribute("width"))
            assertEquals("height for $id", a.getAttribute("height"), b.getAttribute("height"))
        }
        assertEquals(oldDoc.text("KINGDOM").getAttribute("x"), newDoc.text("KINGDOM").getAttribute("x"))
        assertEquals(oldDoc.text("KINGDOM").getAttribute("y"), newDoc.text("KINGDOM").getAttribute("y"))
        assertEquals(oldDoc.text("ALPHA").getAttribute("x"), newDoc.text("ALPHA").getAttribute("x"))
        assertEquals(oldDoc.text("BETA").getAttribute("x"), newDoc.text("BETA").getAttribute("x"))
        assertFalse(newDoc.svg.contains(".heading-2 {"))
    }

    @Test
    fun configuredDefaultApproximationWorksAtEveryRecursiveLevel() {
        val doc = generate(
            timeline(
                """"children": [
                    {"name": "H", "backgroundEvents": [{"name": "Bg", "style": "era", "timespan": {"start": "30", "end": "80", "startApproximate": true}}],
                     "children": [
                        {"name": "Bar", "importance": "major", "timespan": {"start": "30", "end": "80", "startApproximate": true, "endApproximate": false},
                         "children": [
                            {"name": "Ov", "style": "reign", "timespan": {"start": "40", "end": "60", "endApproximate": true}}
                         ]}
                     ]}
                ]""",
                extraConfig = """"approximateDuration": "10y"""",
            ),
        )
        assertTrue(doc.bar("Bg").getAttribute("mask").startsWith("url(#approxFade"))
        assertTrue(doc.bar("Bar").getAttribute("mask").startsWith("url(#approxFade"))
        val ov = doc.rects().first { it.getAttribute("class") == "reign" }
        assertTrue(ov.getAttribute("mask").startsWith("url(#approxFade"))
    }
}
