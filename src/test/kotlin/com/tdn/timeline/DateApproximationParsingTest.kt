package com.tdn.timeline

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineInstant
import com.tdn.util.ModelBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.temporal.ChronoUnit

class DateApproximationParsingTest {
    private fun parse(vararg fields: Pair<String, String>): Timespan {
        val json = JsonObject()
        for ((name, value) in fields) json.addProperty(name, value)
        return requireNotNull(ModelBuilder<Timespan>().fromString(Timespan::class.java, json.toString()))
    }

    private fun days(approximation: Approximation): Double =
        (approximation as Approximation.Duration).days

    private fun between(from: String, to: String): Double =
        requireNotNull(TimeUtilities.getInstant(from)).instant
            .until(requireNotNull(TimeUtilities.getInstant(to)).instant, ChronoUnit.DAYS).toDouble()

    @Test
    fun yearsMonthsAndDaysAreReadAsDates() {
        val years = parse("start" to "430 BC", "end" to "420 BC", "startApproximate" to "440 BC", "endApproximate" to "410BC")
        assertEquals(Approximation.Duration(3653.0, "440 BC"), years.startApproximation)
        assertEquals(Approximation.Duration(3653.0, "410BC"), years.endApproximation)
        assertTrue(years.startApproximate && years.endApproximate)

        val exact = parse(
            "start" to "5/17/1917", "end" to "11/8/1917",
            "startApproximate" to " 5/1917 ", "endApproximate" to "11/22/1917",
        )
        assertEquals(16.0, days(exact.startApproximation), 0.0)
        assertEquals(14.0, days(exact.endApproximation), 0.0)
        assertEquals("5/1917", exact.startApproximation.toString())
    }

    @Test
    fun bareNumbersAreYearsAndSuffixedNumbersAreDurations() {
        val date = parse("start" to "1918", "end" to "1919", "startApproximate" to "1917", "endApproximate" to "1920")
        val duration = parse("start" to "1918", "end" to "1919", "startApproximate" to "1y", "endApproximate" to "2w")
        assertEquals(365.0, days(date.startApproximation), 0.0)
        assertEquals(days(duration.startApproximation), days(date.startApproximation), 0.0)
        assertEquals(365.0, days(date.endApproximation), 0.0)
        assertEquals(14.0, days(duration.endApproximation), 0.0)
    }

    @Test
    fun datesAcrossTheBoundaryBetweenBcAndAdCountNoYearZero() {
        val leavingBc = parse("start" to "1 BC", "end" to "1 BC", "endApproximate" to "1")
        assertEquals(365.0, days(leavingBc.endApproximation), 0.0)

        val enteringAd = parse("start" to "1", "end" to "2", "startApproximate" to "1 BC", "endApproximate" to "1/2/2")
        assertEquals(365.0, days(enteringAd.startApproximation), 0.0)

        val crossing = parse("start" to "2", "end" to "3 BC", "startApproximate" to "5 BC")
        assertEquals(Approximation.parseDurationDays("6y"), days(crossing.startApproximation))
        val across = parse("start" to "5 BC", "end" to "3 BC", "endApproximate" to "2")
        assertEquals(Approximation.parseDurationDays("4y"), days(across.endApproximation))

        val daily = parse(
            "start" to "1/1/1", "end" to "1/3/1",
            "startApproximate" to "12/31/1 BC", "endApproximate" to "2/1/1",
        )
        assertEquals(1.0, days(daily.startApproximation), 0.0)
        assertEquals(29.0, days(daily.endApproximation), 0.0)

        val bcDays = parse("start" to "2/1/1 BC", "end" to "3/1/1 BC", "startApproximate" to "2/1/2 BC")
        assertEquals(Approximation.parseDurationDays("1y"), days(bcDays.startApproximation))
    }

    @Test
    fun otherDatesUseTheExactNumberOfCalendarDays() {
        val span = parse("start" to "3/1/1920", "end" to "4/1/1920", "startApproximate" to "2/28/1920", "endApproximate" to "5/1/1921")
        assertEquals(2.0, days(span.startApproximation), 0.0)
        assertEquals(between("4/1/1920", "5/1/1921"), days(span.endApproximation), 0.0)
    }

    @Test
    fun equalDatesAndDatesOnTheWrongSideAreRejected() {
        val cases = listOf(
            listOf("startApproximate", "430 BC", """startApproximate "430 BC" must be earlier than start "430 BC""""),
            listOf("startApproximate", "1/1/430 BC", """startApproximate "1/1/430 BC" must be earlier than start "430 BC""""),
            listOf("startApproximate", "429 BC", """startApproximate "429 BC" must be earlier than start "430 BC""""),
            listOf("endApproximate", "400 BC", """endApproximate "400 BC" must be later than end "400 BC""""),
            listOf("endApproximate", "401 BC", """endApproximate "401 BC" must be later than end "400 BC""""),
        )
        for ((field, value, message) in cases) {
            val error = assertThrows(message, JsonParseException::class.java) {
                parse("start" to "430 BC", "end" to "400 BC", field to value)
            }
            assertTrue(error.message, error.message.orEmpty().contains(message))
        }
    }

    @Test
    fun endApproximationCanUseAnEndDerivedFromDuration() {
        val span = parse("start" to "1/1/1917", "duration" to "10d", "endApproximate" to "1/21/1917")
        assertEquals(10.0, days(span.endApproximation), 0.0)

        val ad = assertThrows(JsonParseException::class.java) {
            parse("start" to "1/1/1917", "duration" to "10d", "endApproximate" to "1/11/1917")
        }
        assertTrue(ad.message, ad.message.orEmpty().contains("""endApproximate "1/11/1917" must be later than end "1/11/1917""""))

        val bc = assertThrows(JsonParseException::class.java) {
            parse("start" to "12/31/2 BC", "duration" to "1d", "endApproximate" to "2 BC")
        }
        assertTrue(bc.message, bc.message.orEmpty().contains("""endApproximate "2 BC" must be later than end "1/1/1 BC""""))
    }

    @Test
    fun dateApproximationsWithoutTheirDateExplainWhatIsMissing() {
        val start = assertThrows(JsonParseException::class.java) { parse("end" to "10", "startApproximate" to "5") }
        assertTrue(start.message, start.message.orEmpty().contains("""startApproximate "5" needs the corresponding start date"""))
        val end = assertThrows(JsonParseException::class.java) { parse("start" to "10", "endApproximate" to "15") }
        assertTrue(end.message, end.message.orEmpty().contains("needs the corresponding end date"))
        val durations = parse("startApproximate" to "5y", "endApproximate" to "5d")
        assertEquals(1826.0, days(durations.startApproximation), 0.0)
        assertEquals(5.0, days(durations.endApproximation), 0.0)
    }

    @Test
    fun unreadableValuesListAllAcceptedForms() {
        for (value in listOf("", "unknown", "13/1917", "2/30/1917", "440 bc", "13/440 BC", "999999999999", "1917 AD", "0y")) {
            val error = assertThrows(value, JsonParseException::class.java) {
                parse("start" to "1918", "end" to "1920", "startApproximate" to value)
            }
            assertTrue(error.message, error.message.orEmpty().contains(ApproximationValues.ACCEPTED))
        }
    }

    @Test
    fun standaloneAdapterAlsoExplainsAcceptedForms() {
        val gson = GsonBuilder().registerTypeAdapter(Approximation::class.java, ApproximationAdapter()).create()
        for (value in listOf("[]", "25", "\"440 BC\"")) {
            val error = assertThrows(value, JsonParseException::class.java) {
                gson.fromJson(value, Approximation::class.java)
            }
            assertTrue(error.message, error.message.orEmpty().contains(ApproximationValues.ACCEPTED))
        }
    }

    @Test
    fun standaloneAdapterStillReadsDurations() {
        val gson = GsonBuilder().registerTypeAdapter(Approximation::class.java, ApproximationAdapter()).create()
        assertEquals(Approximation.Duration(14.0, "2w"), gson.fromJson("\" 2w \"", Approximation::class.java))
    }

    @Test
    fun errorForAnAnchorWithoutSourceTextStillNamesTheField() {
        val span = Timespan().apply {
            start = TimelineInstant(null, requireNotNull(TimeUtilities.getInstant("100")).instant)
        }
        val resolved = ApproximationValues.resolve(ApproximationBoundary.START, "101", span)
        assertEquals("""startApproximate "101" must be earlier than start """"", resolved.problem)
    }
}
