package com.tdn.timeline.util

import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * A point in time on a timeline, together with the text it was written as in the source data.
 *
 * Instants are compared by the point in time only; the original text is kept for display.
 */
class TimelineInstant(
    val originalString: String?,
    val instant: Instant,
    year: Int = 0,
) {
    /** The year as written in the source, negative for BC years. Not set when derived from a duration. */
    var year: Int = year

    fun getDifferenceInDays(other: TimelineInstant): Int = getDifferenceInDays(other.instant)

    fun getDifferenceInDays(other: Instant): Int = instant.until(other, ChronoUnit.DAYS).toInt()

    fun isAfter(other: TimelineInstant): Boolean = instant.isAfter(other.instant)

    fun isBefore(other: TimelineInstant): Boolean = instant.isBefore(other.instant)

    override fun toString(): String = "$originalString <$instant>"

    override fun equals(other: Any?): Boolean =
        other is TimelineInstant && instant == other.instant

    override fun hashCode(): Int = instant.hashCode()

    companion object {
        /** The current date, at midnight UTC. May be replaced temporarily through [TimelineClock]. */
        @JvmField
        var NOW: TimelineInstant = currentDate()

        internal fun currentDate(): TimelineInstant {
            val now = LocalDateTime.now()
            return TimeUtilities.getInstant(now.year, now.monthValue, now.dayOfMonth)
        }
    }
}
