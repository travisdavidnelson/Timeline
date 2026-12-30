package com.tdn.timeline.svg

import com.tdn.timeline.TimelineEvent

/** Draws background events, optionally with a footprint behind them. */
internal class BackgroundEventRenderer(
    private val cursor: LayoutCursor,
    private val fades: ApproximateFades,
) {
    fun draw(event: TimelineEvent, yStart: Int, yEnd: Int, addFootprint: Boolean, output: StringBuilder) {
        val id = event.name!!.replace(" ", "_")
        val span = event.getTimespan()!!
        val placed = fades.background(span)
        output.append("<g><a xlink:href=\"http://en.wikipedia.org/wiki/$id\" target=\"_blank\">")
        if (addFootprint) {
            output.append(SvgMarkup.rectangle(id, placed.x, yStart, placed.width, yEnd - yStart, "footprint", placed.mask))
        }
        output.append(SvgMarkup.rectangle(id, placed.x, yStart, placed.width, yEnd - yStart, event.style, placed.mask))
        output.append("<title>")
        output.append(event.getAnnotation())
        output.append("</title>")
        output.append("</a></g>\n")
        cursor.backgroundEventCount++
    }
}
