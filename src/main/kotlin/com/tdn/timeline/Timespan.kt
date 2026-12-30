package com.tdn.timeline

import com.google.gson.annotations.SerializedName

import com.tdn.timeline.util.TimelineInstant
import java.time.temporal.ChronoUnit

/**
 * A period of time with optional start and end, either of which may be approximate.
 *
 * A missing end can be implied by a [durationDays]. Computed values are cached, so the
 * first call to [getDuration] fixes the durationDays for later calls.
 */
class Timespan {
    var start: TimelineInstant? = null

    private var end: TimelineInstant? = null

    @SerializedName("duration")
    var durationDays: Long = 0

    /** How certain the start is. */
    var startApproximation: Approximation = Approximation.Exact

    /** How certain the end is. */
    var endApproximation: Approximation = Approximation.Exact

    /** Whether the start is approximate. Setting true selects the default approximation. */
    var startApproximate: Boolean
        get() = startApproximation.isApproximate
        set(value) {
            startApproximation = if (value) Approximation.Default else Approximation.Exact
        }

    /** Whether the end is approximate. Setting true selects the default approximation. */
    var endApproximate: Boolean
        get() = endApproximation.isApproximate
        set(value) {
            endApproximation = if (value) Approximation.Default else Approximation.Exact
        }

    /** The end, derived from the start and durationDays if no end was given. */
    fun getEnd(): TimelineInstant? {
        val knownStart = start
        if (end == null && knownStart != null && durationDays > 0L) {
            val endInstant = knownStart.instant.plus(durationDays, ChronoUnit.DAYS)
            end = TimelineInstant("${durationDays}d", endInstant)
        }
        return end
    }

    fun setEnd(end: TimelineInstant?) {
        this.end = end
    }

    fun getDuration(): Long = getDuration(null)

    /**
     * The durationDays in days, computed from the start and end if not given.
     * An open end runs to [TimelineInstant.NOW]. If [hardStop] is given, the period is
     * clipped to it.
     */
    fun getDuration(hardStop: Timespan?): Long {
        if (durationDays == 0L) {
            var durationDaysStart = start
            val hardStart = hardStop?.start
            if (hardStart != null && hardStart.isAfter(durationDaysStart!!)) {
                durationDaysStart = hardStart
            }
            var durationDaysEnd = TimelineInstant.NOW
            val knownEnd = end
            if (knownEnd != null) {
                durationDaysEnd = knownEnd
            }
            val hardEnd = hardStop?.getEnd()
            if (hardEnd != null && hardEnd.isBefore(durationDaysEnd)) {
                durationDaysEnd = hardEnd
            }
            durationDays = durationDaysStart!!.getDifferenceInDays(durationDaysEnd).toLong()
        }
        return durationDays
    }

    override fun toString(): String = buildString {
        start?.let { append(yearString(it, startApproximate)) }
        end?.let { append(" - ").append(yearString(it, endApproximate)) }
    }

    private fun yearString(instant: TimelineInstant, approximate: Boolean): String =
        "${if (approximate) "c. " else ""}${instant.originalString}"
}
