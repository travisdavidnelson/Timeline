package com.tdn.timeline

import com.tdn.timeline.util.TimeUtilities
import com.tdn.timeline.util.TimelineInstant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** One end of a timespan and the JSON fields that describe it and its approximation. */
internal enum class ApproximationBoundary(val dateField: String, val field: String, val relation: String) {
    START("start", "startApproximate", "earlier"),
    END("end", "endApproximate", "later"),
    ;

    /** The known date of this end, including an end derived from the start and a duration. */
    fun anchor(span: Timespan): TimelineInstant? = when (this) {
        START -> span.start
        END -> span.getEnd()
    }

    fun isOutside(given: TimelineInstant, anchor: TimelineInstant): Boolean = when (this) {
        START -> given.isBefore(anchor)
        END -> given.isAfter(anchor)
    }
}

/** The normalized approximation, or a message explaining why it cannot be used. */
internal data class ResolvedApproximation(
    val approximation: Approximation? = null,
    val problem: String? = null,
)

/**
 * Reads approximation strings for both validation and JSON reading, so the two agree.
 *
 * A duration is a whole number followed by y, m, w or d. A date uses [TimeUtilities], the parser
 * for start and end dates: a year, month/year or month/day/year, optionally followed by BC.
 * The grammars do not overlap, so a bare number such as "1917" is always a year.
 */
internal object ApproximationValues {
    const val ACCEPTED =
        """true, false, a duration such as "25y", "6m", "2w" or "10d", """ +
            """or a date such as "440 BC", "5/1917" or "5/17/1917""""

    private val DURATION_ATTEMPT = Regex("""-?[0-9]+(?:\.[0-9]+)?\s*[A-Za-z]+""")

    /**
     * Converts a duration or date string into a duration fade.
     * When [anchorInvalid] is true, validation has already reported the unreadable start, end
     * or duration, so only the approximation's own syntax is checked.
     */
    fun resolve(
        boundary: ApproximationBoundary,
        text: String,
        span: Timespan,
        anchorInvalid: Boolean = false,
    ): ResolvedApproximation {
        val days = Approximation.parseDurationDays(text)
        if (days != null) return ResolvedApproximation(Approximation.Duration(days, text.trim()))

        val field = boundary.field
        val given = parseDate(text) ?: return ResolvedApproximation(problem = invalid(field, text))
        if (anchorInvalid) return ResolvedApproximation()
        val value = text.trim()
        val anchor = boundary.anchor(span)
            ?: return ResolvedApproximation(
                problem = """${field} "${value}" needs the corresponding ${boundary.dateField} date to measure the approximation from; """ +
                    """add ${boundary.dateField} or use a duration such as "25y"""",
            )
        if (!boundary.isOutside(given, anchor)) {
            return ResolvedApproximation(
                problem = """${field} "${value}" must be ${boundary.relation} than ${boundary.dateField} "${describeAnchor(boundary, anchor)}"""",
            )
        }
        val first = dateOf(if (boundary == ApproximationBoundary.START) given else anchor)
        val last = dateOf(if (boundary == ApproximationBoundary.START) anchor else given)
        // Whole years use the same average year as year durations, so "440 BC" to "430 BC" equals "10y".
        val length = if (first.monthValue == last.monthValue && first.dayOfMonth == last.dayOfMonth) {
            Approximation.yearDays((last.year - first.year).toLong())
        } else {
            ChronoUnit.DAYS.between(first, last).toDouble()
        }
        return ResolvedApproximation(Approximation.Duration(length, value))
    }

    private fun parseDate(text: String): TimelineInstant? =
        try {
            TimeUtilities.getInstant(text)
        } catch (_: RuntimeException) {
            null
        }

    private fun invalid(field: String, text: String): String {
        val trimmed = text.trim()
        val detail = when {
            trimmed.isEmpty() -> "it is empty"
            trimmed.endsWith("BC", ignoreCase = true) && !trimmed.endsWith("BC") -> "\"BC\" must be upper case"
            trimmed.endsWith("BC") -> null
            DURATION_ATTEMPT.matches(trimmed) -> Approximation.durationProblem(trimmed)
            else -> null
        }
        val suffix = if (detail == null) "" else ": ${detail}"
        return """${field} "${text}" is not a valid approximation; accepted values are ${ACCEPTED}${suffix}"""
    }

    private fun describeAnchor(boundary: ApproximationBoundary, anchor: TimelineInstant): String {
        val original = anchor.originalString.orEmpty()
        // Timespan records an end derived from a duration as a number of days, such as "10d".
        if (boundary == ApproximationBoundary.END && original.endsWith("d")) {
            val date = dateOf(anchor)
            val year = if (date.year <= 0) """${1 - date.year} BC""" else date.year.toString()
            return """${date.monthValue}/${date.dayOfMonth}/${year}"""
        }
        return original
    }

    private fun dateOf(instant: TimelineInstant): LocalDate =
        instant.instant.atZone(ZoneOffset.UTC).toLocalDate()
}
