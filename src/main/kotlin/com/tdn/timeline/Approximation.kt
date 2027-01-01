package com.tdn.timeline

/**
 * How certain one end of a timespan is.
 *
 * JSON accepts:
 * - absent, `false` or `"false"`: [Exact]
 * - `true` or `"true"`: [Default], meaning the timeline's configured default
 * - a duration string: [Duration]
 * - a date string, which [TimespanDeserializer] converts into an equivalent [Duration]
 *
 * Duration strings use the same units as timespan durations: a whole number followed by
 * `y` (years), `m` (months), `w` (weeks) or `d` (days), for example `"25y"`, `"6m"` or `"10d"`.
 * The amount must be greater than zero.
 */
sealed class Approximation {
    /** The end is known exactly and is drawn without a fade. */
    object Exact : Approximation()

    /** The end is approximate, and the fade is the timeline's default. */
    object Default : Approximation()

    /** The end is approximate, and the fade covers [days] days of timeline time. */
    data class Duration(val days: Double, val text: String) : Approximation() {
        override fun toString(): String = text
    }

    /** True when this end is drawn with a fade. */
    val isApproximate: Boolean get() = this != Exact

    companion object {
        private const val MAX_DAYS = 100_000_000L
        private val DURATION = Regex("([0-9]+)([ymwd])")
        private val PARTS = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([^0-9\\s].*)?")

        /**
         * Parses a duration string into days, using the same conversion as timespan durations:
         * a year is 365.25 days, a month is 30 days and a week is 7 days.
         * Returns null if [text] is not a positive duration in that format.
         */
        fun parseDurationDays(text: String): Double? {
            val match = DURATION.matchEntire(text.trim()) ?: return null
            val amount = match.groupValues[1].toLongOrNull() ?: return null
            if (amount <= 0L || amount > MAX_DAYS) return null
            val days = when (match.groupValues[2]) {
                "y" -> Math.round(yearDays(amount))
                "m" -> amount * 30
                "w" -> amount * 7
                else -> amount
            }
            return if (days <= MAX_DAYS) days.toDouble() else null
        }

        /** Timeline days in a whole number of years, using the average year of 365.25 days. */
        internal fun yearDays(years: Long): Double = Math.round(years * 365.25).toDouble()

        /** Describes why [text] is not a valid duration, or null if it is valid. */
        fun durationProblem(text: String): String? {
            if (parseDurationDays(text) != null) return null
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return "it is empty"
            if (trimmed.startsWith("-")) return "it is negative"
            val parts = PARTS.matchEntire(trimmed)
            if (parts != null) {
                val amount = parts.groupValues[1]
                val unit = parts.groupValues[2].trim()
                if (unit.isEmpty()) return "it has no unit (use y, m, w or d)"
                if (unit !in setOf("y", "m", "w", "d")) return "unknown unit \"$unit\" (use y, m, w or d)"
                val number = amount.toLongOrNull() ?: return if (amount.contains(".")) "it is not a whole number followed by a unit (use y, m, w or d)" else "it is too large"
                if (number == 0L) return "it is zero"
                if (trimmed.any { it.isWhitespace() }) return "there must be no space between the number and the unit"
                return "it is too large"
            }
            return "it is not a whole number followed by a unit (use y, m, w or d)"
        }
    }
}
