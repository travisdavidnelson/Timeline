package com.tdn.timeline

import com.google.gson.JsonParseException
import com.tdn.timeline.validation.ValidationResult
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApproximationTest {

    @Rule
    @JvmField
    val folder = TemporaryFolder()

    private val fixture by lazy { ApproximationFixture(folder) }

    private fun span(fields: String = ""): Timespan {
        val extra = if (fields.isEmpty()) "" else ",$fields"
        return requireNotNull(
            ModelBuilder<Timespan>().fromString(Timespan::class.java, """{"start":"100","end":"200"${extra}}"""),
        )
    }

    @Test
    fun absentAndFalseAreExactAndTrueUsesTheDefault() {
        val absent = span()
        assertEquals(Approximation.Exact, absent.startApproximation)
        assertEquals(Approximation.Exact, absent.endApproximation)

        val exact = span(""""startApproximate":false,"endApproximate":"false"""")
        assertFalse(exact.startApproximate)
        assertFalse(exact.endApproximate)

        val defaults = span(""""startApproximate":true,"endApproximate":"true"""")
        assertEquals(Approximation.Default, defaults.startApproximation)
        assertEquals(Approximation.Default, defaults.endApproximation)
        assertEquals("c. 100 - c. 200", defaults.toString())

        val nulls = span(""""startApproximate":null,"endApproximate":null""")
        assertFalse(nulls.startApproximate)
        assertFalse(nulls.endApproximate)
    }

    @Test
    fun durationUnitsMatchTimespanDurations() {
        val s = span(""""startApproximate":"25y","endApproximate":"6m"""")
        assertEquals(Approximation.Duration(9131.0, "25y"), s.startApproximation)
        assertEquals(Approximation.Duration(180.0, "6m"), s.endApproximation)
        assertTrue(s.startApproximate)
        assertEquals("25y", s.startApproximation.toString())
        assertEquals(14.0, Approximation.parseDurationDays("2w"))
        assertEquals(10.0, Approximation.parseDurationDays("10d"))

        val model = ModelBuilder<Timespan>()
        for (duration in listOf("25y", "6m", "2w", "10d")) {
            val existing = requireNotNull(model.fromString(Timespan::class.java, """{"start":"100","duration":"$duration"}"""))
            assertEquals(existing.durationDays.toDouble(), Approximation.parseDurationDays(duration))
        }
    }

    @Test
    fun invalidDurationsExplainWhatIsWrong() {
        val cases = mapOf(
            "25 yrs" to """unknown unit "yrs" (use y, m, w or d)""",
            "25" to "it has no unit (use y, m, w or d)",
            "-5y" to "it is negative",
            "0y" to "it is zero",
            "" to "it is empty",
            "2.5y" to "it is not a whole number followed by a unit (use y, m, w or d)",
            "abc" to "it is not a whole number followed by a unit (use y, m, w or d)",
            "5 y" to "there must be no space between the number and the unit",
            "99999999999999999999y" to "it is too large",
            "100000000y" to "it is too large",
        )
        for ((text, problem) in cases) {
            assertNull(text, Approximation.parseDurationDays(text))
            assertEquals(text, problem, Approximation.durationProblem(text))
        }
        assertNull(Approximation.durationProblem("5y"))
    }

    @Test
    fun adapterRejectsInvalidValues() {
        for (value in listOf("25", "[]", "{}", "\"25 yrs\"")) {
            assertThrows(value, JsonParseException::class.java) { span(""""startApproximate":""" + value) }
        }
    }

    @Test
    fun booleanPropertiesReflectTheApproximation() {
        val s = Timespan()
        s.startApproximate = true
        s.endApproximate = true
        assertEquals(Approximation.Default, s.startApproximation)
        assertEquals(Approximation.Default, s.endApproximation)
        s.startApproximate = false
        s.endApproximate = false
        assertEquals(Approximation.Exact, s.startApproximation)
        assertEquals(Approximation.Exact, s.endApproximation)

        val undated = requireNotNull(ModelBuilder<Timespan>().fromString(Timespan::class.java, """{"duration":"5y"}"""))
        assertEquals(Approximation.Default, undated.startApproximation)
        assertEquals(Approximation.Default, undated.endApproximation)
        val specified = requireNotNull(
            ModelBuilder<Timespan>().fromString(Timespan::class.java, """{"duration":"5y","startApproximate":false,"endApproximate":"2y"}"""),
        )
        assertEquals(Approximation.Exact, specified.startApproximation)
        assertEquals(Approximation.Duration(731.0, "2y"), specified.endApproximation)
    }

    @Test
    fun configDefaultIsReadAsADuration() {
        assertNull(TimelineConfig().defaultApproximation())
        val config = requireNotNull(
            ModelBuilder<TimelineConfig>().fromString(TimelineConfig::class.java, """{"approximateDuration":"10y"}"""),
        )
        assertEquals(Approximation.Duration(3653.0, "10y"), config.defaultApproximation())
    }

    @Test
    fun badApproximationValuesNameTheFileLocationAndItem() {
        val people = """
            {"name":"Bad Words","importance":"major","timespan":{"start":"10","end":"40","startApproximate":"25 yrs"}},
            {"name":"Negative","importance":"major","timespan":{"start":"10","end":"40","endApproximate":"-5y"}},
            {"name":"Zero","importance":"major","timespan":{"start":"10","end":"40","startApproximate":"0y"}},
            {"name":"Number","importance":"major","timespan":{"start":"10","end":"40","endApproximate":25}},
            {"name":"Array","importance":"major","timespan":{"start":"10","end":"40","startApproximate":[]}}
        """
        val result = fixture.validate(people = people)
        val prefix = "ERROR history/approx-test.json: dynastyGroups[0].dynasties[0].people"
        expect(result, """$prefix[0].timespan.startApproximate (Bad Words): startApproximate "25 yrs" is not a valid approximation; accepted values are true, false, a duration such as "25y", "6m", "2w" or "10d", or a date such as "440 BC", "5/1917" or "5/17/1917": unknown unit "yrs" (use y, m, w or d)""")
        expect(result, "$prefix[1].timespan.endApproximate (Negative)", "it is negative")
        expect(result, "$prefix[2].timespan.startApproximate (Zero)", "it is zero")
        expect(result, "$prefix[3].timespan.endApproximate (Number)", "not a number")
        expect(result, "$prefix[4].timespan.startApproximate (Array)", """must be true, false, a duration such as "25y", "6m", "2w" or "10d", or a date such as "440 BC", "5/1917" or "5/17/1917"""")
        assertNull(result.project)
    }

    @Test
    fun invalidConfigDefaultsAreReported() {
        val cases = listOf(
            "\"25 yrs\"" to """unknown unit "yrs" (use y, m, w or d)""",
            "\"-5y\"" to "it is negative",
            "\"0d\"" to "it is zero",
            "25" to "approximateDuration must be a duration string",
            "true" to "approximateDuration must be a duration string",
            "{}" to "approximateDuration must be a duration string",
        )
        for ((value, message) in cases) {
            val result = fixture.validate(defaultDuration = value)
            expect(result, "ERROR Approx.json: config.approximateDuration", message)
            assertNull(result.project)
        }
    }

    @Test
    fun validDurationsBooleansAndConfigDefaultAreAccepted() {
        val events = """
            {"name":"Duration","style":"era","timespan":{"start":"10","end":"40","startApproximate":"5y","endApproximate":"10d"}},
            {"name":"Default","style":"era","timespan":{"start":"10","end":"40","startApproximate":true,"endApproximate":"true"}},
            {"name":"Exact","style":"era","timespan":{"start":"10","end":"40","startApproximate":false,"endApproximate":false}}
        """
        val result = fixture.validate(events = events, defaultDuration = "\"25y\"")
        assertEquals(emptyList<String>(), result.errors.map { it.format() })
        assertEquals(emptyList<String>(), result.warnings.map { it.format() })
    }

    private fun expect(result: ValidationResult, first: String, second: String = "") {
        val errors = result.errors.map { it.format() }
        assertTrue("Expected <$first> and <$second> in $errors", errors.any { it.contains(first) && it.contains(second) })
    }
}
