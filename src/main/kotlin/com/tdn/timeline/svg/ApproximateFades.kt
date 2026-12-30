package com.tdn.timeline.svg

import com.tdn.timeline.Approximation
import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.Timespan
import java.util.Locale

/** Collects the gradient and mask definitions for fades of a given duration. */
internal class FadeDefinitions {
    private val definitions = StringBuilder()
    private var nextId = 1

    fun add(left: Int, right: Int, stops: List<FadeStop>): String {
        val id = "approxFade${nextId++}"
        val mask = "${id}mask"
        val width = right - left
        definitions.append("<linearGradient id=\"$id\" gradientUnits=\"userSpaceOnUse\" x1=\"$left\" y1=\"0\" x2=\"$right\" y2=\"0\">")
        for (stop in stops) {
            val offset = ((stop.x - left) / width).coerceIn(0.0, 1.0)
            definitions.append("<stop offset=\"${format(offset)}\" stop-color=\"white\" stop-opacity=\"${format(stop.opacity)}\"/>")
        }
        definitions.append("</linearGradient>")
        definitions.append("<mask id=\"$mask\" maskUnits=\"userSpaceOnUse\" x=\"$left\" y=\"-100000\" width=\"$width\" height=\"200000\">")
        definitions.append("<rect x=\"$left\" y=\"-100000\" width=\"$width\" height=\"200000\" fill=\"url(#$id)\"/></mask>")
        return mask
    }

    fun markup(): String = if (definitions.isEmpty()) "" else "<defs>$definitions</defs>"

    private fun format(value: Double): String = String.format(Locale.US, "%.4f", value)
}

internal data class FadeStop(val x: Double, val opacity: Double)

/**
 * Places a bar and chooses its fade.
 *
 * A duration fade extends outward from the stated date: before the start, or after the end.
 * It is transparent at the outer edge and opaque at the stated date.
 */
internal class ApproximateFades(
    private val config: TimelineConfig,
    private val scale: TimelineScale,
    private val timelineSpan: Timespan,
    private val definitions: FadeDefinitions,
) {
    /** [solidStart] is the visible stated start when the start uses a duration fade. */
    class Bar(val x: Int, val width: Int, val mask: String?, val solidStart: Int? = null)

    private data class Ramp(val from: Double, val to: Double) {
        fun fraction(x: Double): Double =
            if (to <= from) {
                if (x >= to) 1.0 else 0.0
            } else {
                ((x - from) / (to - from)).coerceIn(0.0, 1.0)
            }
    }

    fun person(span: Timespan, fallbackX: Int): Bar = bar(span, fallbackX, config.approximateYearPersonAdjustment, false)

    fun title(span: Timespan, fallbackX: Int): Bar = bar(span, fallbackX, config.approximateYearTitleAdjustment, false)

    fun background(span: Timespan): Bar = bar(span, 0, config.approximateYearBackgroundAdjustment, true)

    private fun bar(span: Timespan, fallbackX: Int, adjustmentYears: Int, background: Boolean): Bar {
        val start = resolve(span.startApproximation)
        val end = resolve(span.endApproximation)
        val timelineStart = timelineSpan.start
        val spanStart = span.start
        val baseX = when {
            spanStart != null -> scale.xOf(TimelineScale.later(spanStart, timelineStart))
            background -> scale.xOf(TimelineScale.later(null, timelineStart))
            else -> fallbackX
        }
        val duration = span.getDuration(timelineSpan)
        // Short background events are not widened for the legacy default approximation.
        val widenLegacy = !background || duration > adjustmentYears * 365L * 10
        val legacyAdjustment = if (widenLegacy) adjustmentYears * 365 else 0

        if (start !is Approximation.Duration && end !is Approximation.Duration) {
            var x = baseX
            var extended = duration
            if (widenLegacy && span.startApproximate) {
                x -= scale.widthOf(legacyAdjustment)
                extended += legacyAdjustment
            }
            if (widenLegacy && span.endApproximate) {
                extended += legacyAdjustment
            }
            val width = scale.widthOf(extended.toInt())
            return Bar(x, width, TimelineScale.maskName(span.startApproximate, span.endApproximate))
        }

        val startExtension = extensionDays(start, legacyAdjustment)
        val endExtension = extensionDays(end, legacyAdjustment)
        val x = if (startExtension > 0) baseX - scale.widthOf(startExtension) else baseX
        val width = pixels(duration + startExtension + endExtension)
        val right = x + width

        // A legacy default fade mixed with a duration has the length it would have
        // if every approximate end used the legacy default.
        fun legacyExtension(approximation: Approximation): Long =
            if (approximation.isApproximate) legacyAdjustment.toLong() else 0L
        val legacyWidth = pixels(duration + legacyExtension(start) + legacyExtension(end)).toDouble()

        val statedStart = if (spanStart != null) scale.xOf(spanStart) else baseX
        val statedEnd = span.getEnd()?.let { scale.xOf(it) } ?: (baseX + pixels(duration))

        val startRamp = when (start) {
            is Approximation.Duration -> Ramp(statedStart - pixels(startExtension.toLong()).toDouble(), statedStart.toDouble())
            Approximation.Default -> Ramp(x.toDouble(), x + LEGACY_FRACTION * legacyWidth)
            Approximation.Exact -> null
        }
        val endRamp = when (end) {
            is Approximation.Duration -> Ramp(statedEnd.toDouble(), statedEnd + pixels(endExtension.toLong()).toDouble())
            Approximation.Default -> Ramp(right - LEGACY_FRACTION * legacyWidth, right.toDouble())
            Approximation.Exact -> null
        }

        val points = sortedSetOf(x.toDouble(), right.toDouble())
        for (ramp in listOfNotNull(startRamp, endRamp)) {
            for (i in 0..SAMPLES) {
                val at = ramp.from + (ramp.to - ramp.from) * i / SAMPLES
                if (at > x && at < right) points.add(at)
            }
        }
        val stops = points.map { at ->
            var opacity = 1.0
            if (startRamp != null) opacity *= startRamp.fraction(at)
            if (endRamp != null) opacity *= 1.0 - endRamp.fraction(at)
            FadeStop(at, opacity.coerceIn(0.0, 1.0))
        }
        val mask = definitions.add(x, right, stops)
        return Bar(x, width, mask, if (start is Approximation.Duration) baseX else null)
    }

    private fun pixels(days: Long): Int = scale.widthOf(days.coerceIn(0L, Int.MAX_VALUE / 2L).toInt())

    private fun resolve(approximation: Approximation): Approximation =
        if (approximation == Approximation.Default) config.defaultApproximation() ?: approximation else approximation

    private fun extensionDays(approximation: Approximation, legacyAdjustment: Int): Int = when (approximation) {
        Approximation.Exact -> 0
        Approximation.Default -> legacyAdjustment
        is Approximation.Duration -> Math.round(approximation.days).coerceIn(1L, Int.MAX_VALUE / 4L).toInt()
    }

    companion object {
        private const val LEGACY_FRACTION = 0.10
        private const val SAMPLES = 8
    }
}
