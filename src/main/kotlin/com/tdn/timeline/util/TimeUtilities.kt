package com.tdn.timeline.util

import java.time.Instant

/**
 * Parses the date formats used in the history data into [TimelineInstant]s.
 *
 * Accepted forms are a year, `month/year` or `month/day/year`, each optionally followed by
 * `BC`. Years are astronomical in the underlying [Instant]: 1 BC is year 0, 2 BC is year -1.
 */
object TimeUtilities {

    private const val BC = "\\s*BC"
    private val DATE_REGEX = Regex("(\\d+(/)?)+(" + BC + ")?")
    private val DIGITS_PATTERN = Regex("(\\d+)")

    @JvmStatic
    fun getInstant(year: Int): TimelineInstant = getInstant(year, 1, 1)

    @JvmStatic
    fun getInstant(year: Int, month: Int, day: Int): TimelineInstant {
        val instantYear = if (year < 0) year + 1 else year
        return TimelineInstant(year.toString(), instantAt(instantYear, month, day), year)
    }

    /** Returns null if [input] is not in one of the accepted forms. */
    @JvmStatic
    fun getInstant(input: String): TimelineInstant? {
        val trimmed = input.trim()
        if (!DATE_REGEX.matches(trimmed)) {
            return null
        }
        val date = YearMonthDay(extractNumerics(trimmed))
        var instantYear = date.year
        if (input.lowercase().contains("bc")) {
            date.year = -date.year
            instantYear = date.year + 1
        }
        return TimelineInstant(trimmed, instantAt(instantYear, date.month, date.day), date.year)
    }

    private fun instantAt(year: Int, month: Int, day: Int): Instant {
        val sign = if (year < 0) "-" else ""
        val text = sign + padYear(year) + Math.abs(year) +
            "-" + padMonthOrDay(month) + Math.abs(month) +
            "-" + padMonthOrDay(day) + Math.abs(day) +
            "T00:00:00Z"
        return Instant.parse(text)
    }

    private fun padYear(year: Int): String {
        val absolute = Math.abs(year)
        return when {
            absolute < 10 -> "000"
            absolute < 100 -> "00"
            absolute < 1000 -> "0"
            else -> ""
        }
    }

    private fun padMonthOrDay(value: Int): String = if (Math.abs(value) < 10) "0" else ""

    private fun extractNumerics(input: String): List<String> =
        DIGITS_PATTERN.findAll(input).map { it.value }.toList()

    private class YearMonthDay(numbers: List<String>) {
        var year: Int
        var month: Int = 1
        var day: Int = 1

        init {
            when (numbers.size) {
                1 -> year = numbers[0].toInt()
                2 -> {
                    month = numbers[0].toInt()
                    year = numbers[1].toInt()
                }
                else -> {
                    month = numbers[0].toInt()
                    day = numbers[1].toInt()
                    year = numbers[2].toInt()
                }
            }
        }
    }
}
