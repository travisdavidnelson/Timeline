package com.tdn.timeline.svg

import com.tdn.timeline.TimelineItem

/** Draws background bands, each with a footprint behind it. */
internal class BackgroundEventRenderer(
    private val cursor: LayoutCursor,
    private val fades: ApproximateFades,
) {
    fun draw(event: TimelineItem, yStart: Int, yEnd: Int, output: StringBuilder) {
        val name = event.name ?: return
        val span = event.effectiveTimespan() ?: return
        val id = name.replace(" ", "_")
        val placed = fades.background(span)
        output.append("<g><a xlink:href=\"http://en.wikipedia.org/wiki/$id\" target=\"_blank\">")
        output.append(SvgMarkup.rectangle(id, placed.x, yStart, placed.width, yEnd - yStart, "footprint", placed.mask))
        output.append(SvgMarkup.rectangle(id, placed.x, yStart, placed.width, yEnd - yStart, event.style, placed.mask))
        output.append("<title>")
        output.append(event.tooltipText(span))
        output.append("</title>")
        output.append("</a></g>\n")
        cursor.backgroundEventCount++
    }
}
