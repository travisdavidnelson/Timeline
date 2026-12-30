package com.tdn.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApproximationDrawingTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture by lazy { ApproximationFixture(folder) }

    private fun person(
        name: String,
        start: String? = null,
        end: String? = null,
        from: String = "30",
        to: String = "80",
    ): String {
        val startField = if (start == null) "" else ""","startApproximate":$start"""
        val endField = if (end == null) "" else ""","endApproximate":$end"""
        return """{"name":"$name","importance":"major","timespan":{"start":"$from","end":"$to"$startField$endField}}"""
    }

    private fun people(vararg values: String) = values.joinToString(",")

    @Test
    fun durationFadesExtendOutwardFromTheStatedDates() {
        val d = fixture.draw(people(person("Exact"), person("Five", "\"5y\"", "\"5y\""), person("Mixed", "\"5y\"", "\"25y\"")))
        val exact = d.bar("Exact")
        val five = d.bar("Five")
        val mixed = d.bar("Mixed")
        assertNull(exact.mask)
        assertEquals(50.0, (exact.x - five.x).toDouble(), 1.0)
        assertEquals(50.0, (five.right - exact.right).toDouble(), 1.0)
        assertEquals(50.0, (exact.x - mixed.x).toDouble(), 1.0)
        assertEquals(250.0, (mixed.right - exact.right).toDouble(), 1.0)

        assertEquals(0.0, d.opacity("Five", five.x.toDouble()), 0.001)
        assertEquals(0.5, d.opacity("Five", exact.x - 25.0), 0.03)
        assertEquals(1.0, d.opacity("Five", exact.x.toDouble()), 0.02)
        assertEquals(1.0, d.opacity("Five", exact.right.toDouble()), 0.02)
        assertEquals(0.5, d.opacity("Five", exact.right + 25.0), 0.03)
        assertEquals(0.0, d.opacity("Five", five.right.toDouble()), 0.001)
        assertEquals(0.5, d.opacity("Mixed", exact.right + 125.0), 0.03)
    }

    @Test
    fun trueKeepsTheLegacyFadeWithoutAConfiguredDefault() {
        val d = fixture.draw(people(person("Both", "true", "true"), person("Start", "true")))
        assertEquals("fadeInOutMask", d.bar("Both").mask)
        assertEquals("fadeInMask", d.bar("Start").mask)
        assertFalse(d.svg.contains("approxFade"))
    }

    @Test
    fun configuredDefaultAppliesToTrueButNotToExplicitDurations() {
        val input = people(
            person("Exact"),
            person("Default", "true", "true"),
            person("Explicit", "\"25y\""),
            person("False", "false", "false"),
        )
        val d = fixture.draw(input, defaultDuration = "\"10y\"")
        val exact = d.bar("Exact")
        val default = d.bar("Default")
        assertEquals(100.0, (exact.x - default.x).toDouble(), 1.0)
        assertEquals(100.0, (default.right - exact.right).toDouble(), 1.0)
        assertEquals(0.5, d.opacity("Default", exact.x - 50.0), 0.03)
        assertEquals(0.5, d.opacity("Default", exact.right + 50.0), 0.03)
        assertEquals(250.0, (exact.x - d.bar("Explicit").x).toDouble(), 1.0)
        assertEquals(exact, d.bar("False"))
        assertEquals(exact.x, d.labelX("Default"))
    }

    @Test
    fun legacyFadeMixedWithADurationKeepsItsOriginalLength() {
        val d = fixture.draw(
            people(
                person("Both", "true", "true"),
                person("StartDefault", "true", "\"25y\""),
                person("EndDefault", "\"25y\"", "true"),
            ),
        )
        val expected = d.bar("Both").width * 0.10
        val start = d.bar("StartDefault")
        val startSolid = d.stops("StartDefault").first { it.opacity == 1.0 }
        assertEquals(expected, startSolid.x - start.x, 0.2)
        assertEquals(0.5, d.opacity("StartDefault", start.x + expected / 2), 0.03)

        val end = d.bar("EndDefault")
        val endSolid = d.stops("EndDefault").last { it.opacity == 1.0 }
        assertEquals(expected, end.right - endSolid.x, 0.2)
        assertEquals(0.5, d.opacity("EndDefault", end.right - expected / 2), 0.03)
    }

    @Test
    fun labelsBeginAtTheStatedStartOnlyForDurationFades() {
        val d = fixture.draw(
            people(
                person("Exact"),
                person("False", "false"),
                person("Default", "true"),
                person("Duration", "\"25y\""),
                person("End only", null, "\"25y\""),
                person("Clipped", "\"25y\"", from = "10 BC", to = "30"),
            ),
        )
        assertEquals(d.bar("Exact").x + 5, d.labelX("Exact"))
        assertEquals(d.bar("False").x + 5, d.labelX("False"))
        assertEquals(d.bar("Default").x + 10, d.labelX("Default"))
        assertEquals(d.bar("Exact").x, d.labelX("Duration"))
        assertEquals(d.bar("Exact").x + 5, d.labelX("End only"))
        assertEquals(50, d.labelX("Clipped"))
    }

    @Test
    fun titlesAndBackgroundEventsAlsoUseDurationFades() {
        val p = """
            {"name":"Ann","importance":"major","timespan":{"start":"30","end":"80"},
             "titles":[{"name":"king","timespan":{"start":"30","end":"80","startApproximate":"5y","endApproximate":"10y"}}]}
        """
        val events = """
            {"name":"Exact era","style":"era","timespan":{"start":"30","end":"80"}},
            {"name":"Long era","style":"era","timespan":{"start":"30","end":"80","startApproximate":"5y","endApproximate":true}},
            {"name":"Short era","style":"era","timespan":{"start":"30","end":"35","startApproximate":"5y","endApproximate":"5y"}}
        """
        val d = fixture.draw(p, events)
        val exact = d.bar("Exact_era")
        val king = d.styledBar("king")
        assertEquals(50.0, (exact.x - king.x).toDouble(), 1.0)
        assertEquals(100.0, (king.right - exact.right).toDouble(), 1.0)
        assertTrue(d.stops(king).isNotEmpty())
        val long = d.bar("Long_era")
        assertEquals(50.0, (exact.x - long.x).toDouble(), 1.0)
        assertTrue(d.stops(long).isNotEmpty())
        val short = d.bar("Short_era")
        assertEquals(0.0, d.stops(short).first().opacity, 0.001)
        assertEquals(0.0, d.stops(short).last().opacity, 0.001)
        assertEquals(150.0, short.width.toDouble(), 1.0)
    }

    @Test
    fun fadesLongerThanTheSpanRemainOrdered() {
        val d = fixture.draw(
            people(
                person("Exact", from = "40", to = "45"),
                person("Start", "\"40y\"", from = "40", to = "45"),
                person("End", end = "\"40y\"", from = "40", to = "45"),
            ),
        )
        val exact = d.bar("Exact")
        assertEquals(400.0, (exact.x - d.bar("Start").x).toDouble(), 1.0)
        assertEquals(400.0, (d.bar("End").right - exact.right).toDouble(), 1.0)
        for (id in listOf("Start", "End")) assertValid(d, id)
        val start = d.stops("Start").map { it.opacity }
        assertEquals(start.sorted(), start)
        val end = d.stops("End").map { it.opacity }
        assertEquals(end.sortedDescending(), end)
    }

    @Test
    fun overlappingFadesNeverReachFullOpacity() {
        // The stated end is before the stated start, so the outward fades overlap.
        val d = fixture.draw(people(person("Overlap", "\"20y\"", "\"20y\"", from = "50", to = "40")))
        assertValid(d, "Overlap")
        val opacities = d.stops("Overlap").map { it.opacity }
        assertTrue(opacities.toString(), opacities.any { it > 0.0 })
        assertTrue(opacities.toString(), opacities.all { it < 1.0 })
        assertEquals(0.0, opacities.first(), 0.001)
        assertEquals(0.0, opacities.last(), 0.001)
    }

    @Test
    fun overlappingLegacyAndDurationFadesAreCombined() {
        val d = fixture.draw(people(person("Overlap", "true", "\"20y\"", from = "42", to = "40")))
        assertValid(d, "Overlap")
        assertTrue(d.stops("Overlap").all { it.opacity < 1.0 })
    }

    @Test
    fun spansClippedAtTheTimelineEdgesKeepValidFades() {
        val d = fixture.draw(
            people(
                person("Left", "\"25y\"", "\"10y\"", from = "10 BC", to = "30"),
                person("Right", "\"10y\"", "\"25y\"", from = "90", to = "200"),
                person("Whole", "\"10y\"", "\"10y\"", from = "10 BC", to = "200"),
                person("Partial", "\"10y\"", "\"10y\"", from = "2", to = "119"),
            ),
        )
        for (id in listOf("Left", "Right", "Whole", "Partial")) assertValid(d, id)

        // The left fade began well before the timeline, so the visible start is already solid.
        assertEquals(1.0, d.opacity("Left", 50.0), 0.001)
        // An end far beyond the timeline does not create a fade inside the visible span.
        assertEquals(1.0, d.opacity("Right", 1240.0), 0.001)
        assertEquals(1.0, d.opacity("Whole", 600.0), 0.001)
        assertEquals(50, d.labelX("Whole"))
        assertEquals(0.0, d.stops("Partial").first().opacity, 0.001)
        assertEquals(0.0, d.stops("Partial").last().opacity, 0.001)
    }

    @Test
    fun falseDrawsTheSameExactBarAsAbsent() {
        val d = fixture.draw(people(person("Exact"), person("False", "false", "false")))
        assertEquals(d.bar("Exact"), d.bar("False"))
        assertEquals(d.labelX("Exact"), d.labelX("False"))
    }

    private fun assertValid(d: ApproximationFixture.Drawing, id: String) {
        val bar = d.bar(id)
        assertTrue("$id has a positive width", bar.width > 0)
        val stops = d.stops(id)
        assertTrue(stops.size >= 2)
        assertEquals(bar.x.toDouble(), stops.first().x, 0.01)
        assertEquals(bar.right.toDouble(), stops.last().x, 0.2)
        for ((a, b) in stops.zipWithNext()) {
            assertTrue("$id stops are out of order: $stops", b.x >= a.x)
        }
        assertTrue("$id invalid opacity: $stops", stops.all { it.opacity >= 0.0 && it.opacity <= 1.0 })
    }
}
