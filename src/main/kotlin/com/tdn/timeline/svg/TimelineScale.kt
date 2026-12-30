package com.tdn.timeline.svg

import com.tdn.timeline.util.TimelineInstant

/** Converts points in time to horizontal pixel positions, and durations to pixel widths. */
internal class TimelineScale(
    private val pixelsPerYear: Int,
    private val xStart: Int,
    private val minDisplayInstant: TimelineInstant,
) {
    private var slope = 0.0

    fun xOf(instant: TimelineInstant?): Int {
        val target = instant ?: return xStart
        return Math.round(slope() * minDisplayInstant.getDifferenceInDays(target)).toInt() + xStart
    }

    fun widthOf(durationInDays: Int): Int = Math.max(1, Math.round(slope() * durationInDays).toInt())

    private fun slope(): Double {
        if (slope == 0.0) {
            slope = pixelsPerYear / 365.25
            println("Timeline has $slope pixels/day")
        }
        return slope
    }

    companion object {
        /** The later of two instants, ignoring nulls. */
        fun later(first: TimelineInstant?, second: TimelineInstant?): TimelineInstant? =
            if (first == null || (second != null && second.isAfter(first))) second else first

        fun maskName(startApproximate: Boolean, endApproximate: Boolean): String? = when {
            startApproximate && !endApproximate -> TimelineSvgBuilder.FADE_IN_MASK
            endApproximate && !startApproximate -> TimelineSvgBuilder.FADE_OUT_MASK
            startApproximate && endApproximate -> TimelineSvgBuilder.FADE_IN_OUT_MASK
            else -> null
        }
    }
}
