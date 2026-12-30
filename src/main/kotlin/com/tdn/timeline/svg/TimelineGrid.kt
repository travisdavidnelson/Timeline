package com.tdn.timeline.svg

import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineInstant

/** Draws the year gridlines and year labels across the horizontal timeline lines. */
internal class TimelineGrid(
    private val config: TimelineConfig,
    private val minDisplayInstant: TimelineInstant,
    private val maxDisplayInstant: TimelineInstant,
    private val timelineYPositions: List<Int>,
    private val instantToX: (TimelineInstant?) -> Int,
    private val majorTickHalfLength: Int,
    private val minorTickHalfLength: Int,
    private val tickHalfLength: Int,
) {
    fun draw(): String {
        val result = StringBuilder()
        val majorTickYears = config.majorTickYears
        val minorTickYears = config.minorTickYears
        val halfMajorTickYears = majorTickYears / 2
        for (year in minDisplayInstant.year..maxDisplayInstant.year) {
            if (year == 0) {
                continue
            }
            if (year % majorTickYears == 0 || year == 1) {
                drawMajorYear(year, result)
            }
            if (year % halfMajorTickYears == 0 && year % majorTickYears != 0) {
                drawHalfMajorYear(year, result)
            }
            if (year % minorTickYears == 0) {
                val yearInstant = TimeUtilities.getInstant(year)
                forEachLine { y, isFirst, isLast ->
                    result.append(tickLine(instantToX(yearInstant), y, isFirst, isLast, minorTickHalfLength))
                }
            }
        }
        return result.toString()
    }

    private fun drawMajorYear(year: Int, result: StringBuilder) {
        val yearInstant = TimeUtilities.getInstant(year)
        var minY = 1000
        var maxY = 0
        forEachLine { y, isFirst, isLast ->
            minY = minOf(minY, y)
            maxY = maxOf(maxY, y)
            result.append(tickLine(instantToX(yearInstant), y, isFirst, isLast, majorTickHalfLength))
        }
        result.append(SvgMarkup.verticalLine(instantToX(yearInstant), minY, maxY, "timeline"))
        val yearString = yearString(year)
        val textXDiff = 20 * yearString.length
        val yearClass = if (year % 1000 == 0 || year == 1) "yearMajor" else "year"
        result.append(SvgMarkup.text(yearString, instantToX(yearInstant) - textXDiff, minY - config.topYearOffset, yearClass))
        result.append(SvgMarkup.text(yearString, instantToX(yearInstant) - textXDiff, maxY + config.bottomYearOffset, yearClass))
    }

    private fun drawHalfMajorYear(year: Int, result: StringBuilder) {
        val yearInstant = TimeUtilities.getInstant(year)
        val yearString = yearString(year)
        val textXDiff = 13 * yearString.length
        val topYearOffset = 2 * config.topYearOffset
        val bottomYearOffset = 4 * config.topYearOffset
        forEachLine { y, isFirst, isLast ->
            result.append(tickLine(instantToX(yearInstant), y, isFirst, isLast, tickHalfLength))
            if (!isFirst) {
                result.append(SvgMarkup.text(yearString, instantToX(yearInstant) - textXDiff, y - topYearOffset, "yearMinor"))
            }
            if (!isLast) {
                result.append(SvgMarkup.text(yearString, instantToX(yearInstant) - textXDiff, y + bottomYearOffset, "yearMinor"))
            }
        }
    }

    private inline fun forEachLine(action: (y: Int, isFirst: Boolean, isLast: Boolean) -> Unit) {
        for (i in timelineYPositions.indices) {
            action(timelineYPositions[i], i == 0, i == timelineYPositions.size - 1)
        }
    }

    private fun tickLine(x: Int, y: Int, isFirst: Boolean, isLast: Boolean, halfLength: Int): String {
        val y1 = if (isFirst) y else y - halfLength
        val y2 = if (isLast) y else y + halfLength
        return SvgMarkup.verticalLine(x, y1, y2, "timeline")
    }

    private fun yearString(year: Int): String = when {
        year < 0 -> "${Math.abs(year)} BC"
        year == 1 -> "AD 1"
        else -> year.toString()
    }
}
