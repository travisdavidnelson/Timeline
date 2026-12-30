package com.tdn.timeline.svg

import com.tdn.timeline.DrawKind
import com.tdn.timeline.LegacyKind
import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.TimelineItem
import com.tdn.timeline.util.TimelineInstant
import java.util.Locale

/**
 * Draws the sections of a [TimelineItem] tree and hands each item to the layout rules of its format.
 *
 * A legacy channel and a recursive section are laid out differently, so [drawSection] keeps the
 * two apart. Items inside them are drawn by [LegacyLayoutRenderer] or [RecursiveLayoutRenderer].
 */
internal class ItemRenderer(
    config: TimelineConfig,
    scale: TimelineScale,
    minDisplayInstant: TimelineInstant,
    maxDisplayInstant: TimelineInstant,
    cursor: LayoutCursor,
    fades: ApproximateFades,
    backgroundEvents: BackgroundEventRenderer,
) {
    private val drawing: ItemDrawing
    private val legacy: LegacyLayoutRenderer

    init {
        val bars = BarRenderer(config, cursor, fades, backgroundEvents)
        drawing = ItemDrawing(config, scale, minDisplayInstant, maxDisplayInstant, cursor, backgroundEvents, bars)
        legacy = LegacyLayoutRenderer(drawing)
        drawing.recursive = RecursiveLayoutRenderer(drawing, legacy)
    }

    /** Heading depths drawn in this timeline (1 = dynasty, 2 = heading-2, ...). */
    val usedHeadingDepths: Set<Int> get() = drawing.usedHeadingDepths

    private val config get() = drawing.config
    private val cursor get() = drawing.cursor

    fun drawSection(
        section: TimelineItem,
        channelStart: Int,
        timelineLines: StringBuilder,
        foreground: StringBuilder,
        backgroundMid: StringBuilder,
        backgroundMin: StringBuilder,
    ): Int {
        return if (section.legacy?.kind == LegacyKind.CHANNEL) {
            drawLegacyChannel(section, channelStart, timelineLines, foreground, backgroundMid, backgroundMin)
        } else {
            drawRecursiveSection(section, channelStart, timelineLines, foreground, backgroundMid, backgroundMin)
        }
    }

    /** A legacy channel: one timeline line per history, and backgrounds drawn behind the whole channel. */
    private fun drawLegacyChannel(
        section: TimelineItem,
        channelStart: Int,
        timelineLines: StringBuilder,
        foreground: StringBuilder,
        backgroundMid: StringBuilder,
        backgroundMin: StringBuilder,
    ): Int {
        val sectionBackgrounds = ArrayList<TimelineItem>()
        println("  adding channel ${section.name} ${section.resources}")
        for (child in section.children) {
            timelineLines.append(drawing.horizontalLine(channelStart))
            if (child.legacy?.kind == LegacyKind.HISTORY) {
                legacy.drawHistory(child, channelStart, foreground, backgroundMin, sectionBackgrounds)
            } else {
                val startY = channelStart + config.dynastyBackgroundTitleOffset
                cursor.dynastyStart = startY
                cursor.nextPersonYStart = startY
                drawing.recursive.drawItem(child, DrawKind.SECTION, 1, startY, channelStart, foreground, backgroundMin, sectionBackgrounds)
            }
        }
        for (bg in sectionBackgrounds) {
            println("  adding backgroundEvent $bg")
            drawing.backgroundEvents.draw(bg, channelStart, cursor.maxLifetimeYEnd + config.dynastyDiff, backgroundMid)
        }
        val textYStart = cursor.maxLifetimeYEnd - config.channelYOffset
        val label = (section.name ?: "").uppercase(Locale.getDefault())
        foreground.append(SvgMarkup.text(label, config.channelXOffset, textYStart, "channel"))
        cursor.channelCount++
        return cursor.maxLifetimeYEnd + config.dynastyDiff
    }

    /** A recursive section: one timeline line, and its own background events behind it. */
    private fun drawRecursiveSection(
        section: TimelineItem,
        channelStart: Int,
        timelineLines: StringBuilder,
        foreground: StringBuilder,
        backgroundMid: StringBuilder,
        backgroundMin: StringBuilder,
    ): Int {
        val sectionBackgrounds = ArrayList<TimelineItem>()
        timelineLines.append(drawing.horizontalLine(channelStart))
        val childrenStartY = channelStart + config.dynastyBackgroundTitleOffset
        cursor.dynastyStart = childrenStartY
        cursor.nextPersonYStart = childrenStartY
        val visibleChildren = section.children.filter { it.effectiveDraw(DrawKind.SECTION) != DrawKind.BACKGROUND }
        val inlineBackgrounds = section.children.filter { it.effectiveDraw(DrawKind.SECTION) == DrawKind.BACKGROUND }
        for (child in visibleChildren) {
            drawing.recursive.drawItem(child, DrawKind.SECTION, 1, childrenStartY, channelStart, foreground, backgroundMin, sectionBackgrounds)
        }
        if (cursor.maxLifetimeYEnd < channelStart + config.dynastyDiff) {
            cursor.maxLifetimeYEnd = channelStart + config.dynastyDiff
        }
        val sectionBottom = cursor.maxLifetimeYEnd + config.dynastyDiff
        for (bg in section.backgroundEvents + inlineBackgrounds + sectionBackgrounds) {
            drawing.backgroundEvents.draw(bg, channelStart, sectionBottom, backgroundMid)
        }
        if (!section.name.isNullOrBlank()) {
            val textYStart = cursor.maxLifetimeYEnd - config.channelYOffset
            foreground.append(SvgMarkup.text(section.name.uppercase(Locale.getDefault()), config.channelXOffset, textYStart, "channel"))
        }
        cursor.channelCount++
        return sectionBottom
    }

    /**
     * Draws a top-level item that is not a section, in the band shared by such items.
     * [childrenStartY] is where that band's items start, which `align: "start"` returns to.
     * [channelStart] is the band's timeline line, used when the item is a legacy history.
     */
    fun drawTopLevelItem(
        item: TimelineItem,
        childrenStartY: Int,
        channelStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        sectionBackgrounds: MutableList<TimelineItem>,
    ) {
        drawing.recursive.drawItem(item, null, 1, childrenStartY, channelStart, foreground, backgroundMin, sectionBackgrounds)
    }
}
