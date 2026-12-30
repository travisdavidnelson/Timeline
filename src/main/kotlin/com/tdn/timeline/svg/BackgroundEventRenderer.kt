package com.tdn.timeline.svg

import com.tdn.timeline.Timeline
import com.tdn.timeline.TimelineEvent

/** Draws background events, optionally with a footprint behind them. */
internal class BackgroundEventRenderer(
    private val timeline: Timeline,
    private val scale: TimelineScale,
    private val cursor: LayoutCursor,
) {
    private val approximateAdjustment = timeline.config.approximateYearBackgroundAdjustment

    fun draw(event: TimelineEvent, yStart: Int, yEnd: Int, addFootprint: Boolean, output: StringBuilder) {
        val id = event.name!!.replace(" ", "_")
        val span = event.getTimespan()!!
        var x = scale.xOf(TimelineScale.later(span.start, timeline.getTimespan()!!.start))
        var duration = span.getDuration(timeline.getTimespan())
        // Short background events are not widened for approximate dates.
        if (duration > approximateAdjustment * 365 * 10) {
            if (span.startApproximate) {
                x -= scale.widthOf(approximateAdjustment * 365)
                duration += approximateAdjustment * 365
            }
            if (span.endApproximate) {
                duration += approximateAdjustment * 365
            }
        }
        val width = scale.widthOf(duration.toInt())
        val mask = TimelineScale.maskName(span.startApproximate, span.endApproximate)
        output.append("<g><a xlink:href=\"http://en.wikipedia.org/wiki/$id\" target=\"_blank\">")
        if (addFootprint) {
            output.append(SvgMarkup.rectangle(id, x, yStart, width, yEnd - yStart, "footprint", mask))
        }
        output.append(SvgMarkup.rectangle(id, x, yStart, width, yEnd - yStart, event.style, mask))
        output.append("<title>")
        output.append(event.getAnnotation())
        output.append("</title>")
        output.append("</a></g>\n")
        cursor.backgroundEventCount++
    }
}
