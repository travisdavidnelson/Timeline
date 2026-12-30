package com.tdn.timeline.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TimeUtilitiesTest {

    private fun parsed(input: String): TimelineInstant = TimeUtilities.getInstant(input)!!

    @Test
    fun parsesYearMonthAndDay() {
        assertEquals(Instant.parse("2019-01-01T00:00:00Z"), parsed("2019").instant)
        assertEquals(Instant.parse("2019-02-01T00:00:00Z"), parsed("2/2019").instant)
        assertEquals(Instant.parse("2019-02-01T00:00:00Z"), parsed("2/1/2019").instant)
        assertEquals(Instant.parse("1974-07-26T00:00:00Z"), parsed("7/26/1974").instant)
        assertEquals(365, parsed("2019").getDifferenceInDays(parsed("2020")))
        assertEquals(31, parsed("2019").getDifferenceInDays(parsed("2/1/2019")))
    }

    @Test
    fun parsesBcYearsAsAstronomicalYears() {
        assertEquals(Instant.parse("-0049-01-01T00:00:00Z"), parsed("50 BC").instant)
        assertEquals(Instant.parse("-0049-01-01T00:00:00Z"), parsed("50BC").instant)
        assertEquals(-50, parsed("50 BC").year)
        assertEquals(Instant.parse("-0043-03-15T00:00:00Z"), parsed("3/15/44 BC").instant)
        assertEquals(-44, parsed("3/15/44 BC").year)
        // 1 BC is the year 0.
        assertEquals(Instant.parse("0000-01-01T00:00:00Z"), parsed("1 BC").instant)
    }

    @Test
    fun keepsTheTrimmedSourceText() {
        assertEquals("9/1/1714", parsed("9/1/1714  ").originalString)
        assertEquals("50 BC", parsed(" 50 BC ").originalString)
    }

    @Test
    fun questionableLowerCaseBcIsNotRecognisedAsADate() {
        // The date pattern only accepts upper-case "BC", so the later case-insensitive BC check never sees these.
        assertNull(TimeUtilities.getInstant("50 bc"))
        assertNull(TimeUtilities.getInstant("50 Bc"))
        assertEquals(-50, parsed("50 BC").year)
    }

    @Test
    fun returnsNullForInputThatIsNotADate() {
        assertNull(TimeUtilities.getInstant(""))
        assertNull(TimeUtilities.getInstant("abc"))
        assertNull(TimeUtilities.getInstant("BC"))
        assertNull(TimeUtilities.getInstant("2019 AD"))
        assertNull(TimeUtilities.getInstant("12-2019"))
    }

    @Test(expected = java.time.format.DateTimeParseException::class)
    fun invalidMonthFailsWhileParsing() {
        TimeUtilities.getInstant("13/2019")
    }

    @Test
    fun buildsInstantsFromNumericDates() {
        assertEquals(Instant.parse("2019-01-01T00:00:00Z"), TimeUtilities.getInstant(2019).instant)
        assertEquals(Instant.parse("2019-02-01T00:00:00Z"), TimeUtilities.getInstant(2019, 2, 1).instant)
        assertEquals(Instant.parse("-0049-01-01T00:00:00Z"), TimeUtilities.getInstant(-50).instant)
        assertEquals("-50", TimeUtilities.getInstant(-50).originalString)
        assertEquals(2019, TimeUtilities.getInstant(2019).year)
    }

    @Test
    fun padsLargeAndSmallYears() {
        assertEquals(Instant.parse("0999-01-01T00:00:00Z"), TimeUtilities.getInstant(999).instant)
            }

    @Test(expected = java.time.format.DateTimeParseException::class)
    fun questionableYearsAbove9999CannotBeParsed() {
        // Years above 9999 are written without the "+" sign that Instant.parse requires.
        TimeUtilities.getInstant(12000)
            }

    @Test
    fun padsNegativeYears() {
        assertEquals(Instant.parse("-0999-01-01T00:00:00Z"), TimeUtilities.getInstant(-1000).instant)
        assertEquals(Instant.parse("-9999-01-01T00:00:00Z"), TimeUtilities.getInstant(-10000).instant)
    }
}
