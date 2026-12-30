package com.tdn.timeline.svg

import com.tdn.timeline.DrawKind
import com.tdn.timeline.ItemAlign
import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.TimelineItem
import java.util.Locale

/** Draws bars (legacy people and recursive bars) and the overlays drawn on them. */
internal class BarRenderer(
    private val config: TimelineConfig,
    private val cursor: LayoutCursor,
    private val fades: ApproximateFades,
    private val backgroundEvents: BackgroundEventRenderer,
) {
    /**
     * Draws one bar and its overlays. [isLegacyPerson] keeps the legacy rule that a person
     * never restarts at the top of its dynasty, which `align: "start"` can do for a recursive bar.
     */
    fun drawBar(
        item: TimelineItem,
        parentChildrenStartY: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        isLegacyPerson: Boolean,
    ): SubtreeSpan? {
        if (!isLegacyPerson && item.align == ItemAlign.START) {
            cursor.nextPersonYStart = parentChildrenStartY
        }
        val span = item.effectiveTimespan() ?: return null
        val name = item.name ?: return null
        val importance = item.importance ?: TimelineItem.MINOR
        val height = config.getHeight(importance) ?: return null
        val xOffset = config.getXOffset(importance) ?: return null
        val yOffset = config.getYOffset(importance) ?: return null

        println("  adding lifetime $item")
        val id = cleanForId(name)
        val reference = "http://en.wikipedia.org/wiki/$id"
        val placed = fades.person(span, cursor.lastPersonX)
        val x = placed.x
        val width = placed.width
        val y = cursor.nextPersonYStart
        val styleClass = item.style ?: config.defaultPersonStyle

        foreground.append("<g><a xlink:href=\"$reference\" target=\"_blank\">")
        foreground.append(SvgMarkup.rectangle(id, x, y, width, height, styleClass, placed.mask))

        val solidStart = placed.solidStart
        var textX = x + xOffset
        if (solidStart != null) {
            textX = solidStart
        } else if (span.startApproximate) {
            textX += xOffset
        }

        foreground.append("<title>")
        foreground.append(item.tooltipText(span))
        foreground.append("</title>")

        val overlayChildren = item.children.filter { it.effectiveDraw(DrawKind.BAR) == DrawKind.OVERLAY }
        val inlineBackgrounds = item.children.filter { it.effectiveDraw(DrawKind.BAR) == DrawKind.BACKGROUND }
        for (overlay in overlayChildren) {
            drawOverlay(overlay, y, height, foreground)
        }

        foreground.append(SvgMarkup.text(name.uppercase(Locale.getDefault()), textX, y + yOffset, importance))
        foreground.append("</a></g>\n")

        if (item.fate != null) {
            foreground.append("<g><a xlink:href=\"$reference\" target=\"_blank\">")
            foreground.append(SvgMarkup.rectangle(id, x + width - config.fateWidth, y, config.fateWidth, height, "fate", null))
            foreground.append("<title>")
            foreground.append(item.fate)
            foreground.append("</title>")
            foreground.append("</a></g>\n")
        }

        val allBackgrounds = item.backgroundEvents + inlineBackgrounds
        if (allBackgrounds.isNotEmpty()) {
            val bgTop = y - config.lifetimeYDiff
            val bgBottom = y + height + config.lifetimeYDiff
            for (bg in allBackgrounds) {
                backgroundEvents.draw(bg, bgTop, bgBottom, backgroundMin)
            }
        }

        cursor.nextPersonYStart = y + height + config.lifetimeYDiff
        if (cursor.maxLifetimeYEnd < cursor.nextPersonYStart) {
            cursor.maxLifetimeYEnd = cursor.nextPersonYStart
        }
        cursor.lastPersonX = x + width
        cursor.peopleCount++
        return SubtreeSpan(y, y + height)
    }

    private fun drawOverlay(overlay: TimelineItem, barY: Int, barHeight: Int, output: StringBuilder) {
        val span = overlay.effectiveTimespan() ?: return
        val placed = fades.title(span, cursor.lastPersonX)
        output.append("<g>")
        output.append(SvgMarkup.rectangle(null, placed.x, barY, placed.width, barHeight, overlay.style, placed.mask))
        output.append("<title>")
        output.append(overlay.tooltipText(span))
        output.append("</title>")
        output.append("</g>\n")
        for (child in overlay.children) {
            if (child.effectiveDraw(DrawKind.OVERLAY) == DrawKind.OVERLAY) {
                drawOverlay(child, barY, barHeight, output)
            }
        }
    }

    companion object {
        private fun cleanForId(input: String): String = input
            .replace(" ", "_")
            .replace("á", "a")
            .replace("é", "e")
            .replace("è", "e")
            .replace("É", "E")
            .replace("ñ", "n")
            .replace("ú", "u")
            .replace("&#9792;", "")
    }
}
