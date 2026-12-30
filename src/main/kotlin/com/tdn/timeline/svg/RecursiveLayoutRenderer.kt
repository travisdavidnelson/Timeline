package com.tdn.timeline.svg

import com.tdn.timeline.DrawKind
import com.tdn.timeline.ItemAlign
import com.tdn.timeline.LegacyKind
import com.tdn.timeline.TimelineItem
import java.util.Locale

/**
 * Layout rules of the recursive format: any item can hold children, so placement follows
 * the item's role (group, heading, bar) and its depth rather than a fixed level.
 *
 * Also dispatches a legacy history that a recursive item pulled in through `resources`.
 */
internal class RecursiveLayoutRenderer(
    private val drawing: ItemDrawing,
    private val legacy: LegacyLayoutRenderer,
) {
    private val config = drawing.config
    private val cursor = drawing.cursor
    private val scale = drawing.scale

    fun drawItem(
        item: TimelineItem,
        parentDraw: DrawKind?,
        headingDepth: Int,
        parentChildrenStartY: Int,
        channelStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        sectionBackgrounds: MutableList<TimelineItem>,
    ): SubtreeSpan? {
        if (item.legacy?.kind == LegacyKind.HISTORY) {
            val bgTarget = ArrayList<TimelineItem>()
            val span = legacy.drawHistory(item, channelStart, foreground, backgroundMin, bgTarget)
            if (parentDraw == DrawKind.SECTION) {
                sectionBackgrounds.addAll(bgTarget)
            } else if (span != null && bgTarget.isNotEmpty()) {
                val bgTop = span.minY - config.dynastyBackgroundTitleOffset - config.lifetimeYDiff
                val bgBottom = span.maxY + config.lifetimeYDiff * 3
                for (bg in bgTarget) {
                    drawing.backgroundEvents.draw(bg, bgTop, bgBottom, backgroundMin)
                }
            }
            return span
        }

        val kind = item.effectiveDraw(parentDraw)
        return when (kind) {
            DrawKind.BACKGROUND -> null
            DrawKind.GROUP -> drawGroup(item, headingDepth, parentChildrenStartY, channelStart, foreground, backgroundMin, sectionBackgrounds)
            DrawKind.HEADING, DrawKind.SECTION -> drawHeading(item, headingDepth, parentChildrenStartY, channelStart, foreground, backgroundMin, sectionBackgrounds)
            DrawKind.BAR -> drawing.bars.drawBar(item, parentChildrenStartY, foreground, backgroundMin, isLegacyPerson = false)
            DrawKind.OVERLAY -> null
        }
    }

    private fun drawGroup(
        item: TimelineItem,
        headingDepth: Int,
        parentChildrenStartY: Int,
        channelStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        sectionBackgrounds: MutableList<TimelineItem>,
    ): SubtreeSpan? {
        if (item.align == ItemAlign.START) {
            cursor.nextPersonYStart = parentChildrenStartY
        }
        val groupStartY = cursor.nextPersonYStart
        val childBg = StringBuilder()
        val itemBackgrounds = item.backgroundEvents + item.children.filter { it.effectiveDraw(DrawKind.GROUP) == DrawKind.BACKGROUND }
        val visibleChildren = item.children.filter { it.effectiveDraw(DrawKind.GROUP) != DrawKind.BACKGROUND }

        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (child in visibleChildren) {
            val span = drawItem(child, DrawKind.GROUP, headingDepth, groupStartY, channelStart, foreground, childBg, sectionBackgrounds)
            if (span != null) {
                minY = minOf(minY, span.minY)
                maxY = maxOf(maxY, span.maxY)
            }
        }
        if (itemBackgrounds.isNotEmpty() && minY <= maxY) {
            val bgTop = minY - config.lifetimeYDiff
            val bgBottom = maxY + config.lifetimeYDiff * 2
            for (bg in itemBackgrounds) {
                drawing.backgroundEvents.draw(bg, bgTop, bgBottom, backgroundMin)
            }
        }
        backgroundMin.append(childBg)
        return if (minY <= maxY) SubtreeSpan(minY, maxY) else null
    }

    private fun drawHeading(
        item: TimelineItem,
        headingDepth: Int,
        parentChildrenStartY: Int,
        channelStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        sectionBackgrounds: MutableList<TimelineItem>,
    ): SubtreeSpan {
        if (item.align == ItemAlign.START) {
            cursor.nextPersonYStart = parentChildrenStartY
        }
        val spacing = headingSpacing(headingDepth)
        val headingY = cursor.nextPersonYStart + spacing
        drawing.usedHeadingDepths.add(headingDepth)
        cursor.dynastyStart = headingY
        val childrenStartY = headingY + config.lifetimeYDiff
        cursor.nextPersonYStart = childrenStartY

        val childBg = StringBuilder()
        val itemBackgrounds = item.backgroundEvents + item.children.filter { it.effectiveDraw(DrawKind.HEADING) == DrawKind.BACKGROUND }
        val visibleChildren = item.children.filter { it.effectiveDraw(DrawKind.HEADING) != DrawKind.BACKGROUND }

        var maxY = childrenStartY
        for (child in visibleChildren) {
            val span = drawItem(child, DrawKind.HEADING, headingDepth + 1, childrenStartY, channelStart, foreground, childBg, sectionBackgrounds)
            if (span != null) {
                maxY = maxOf(maxY, span.maxY)
            }
        }
        cursor.nextPersonYStart = maxOf(cursor.nextPersonYStart, maxY + config.lifetimeYDiff)
        if (cursor.maxLifetimeYEnd < cursor.nextPersonYStart) {
            cursor.maxLifetimeYEnd = cursor.nextPersonYStart
        }

        val headerInstant = item.headerStart ?: item.timespan?.start ?: firstDescendantInstant(item) ?: drawing.minDisplayInstant
        val headingClass = if (headingDepth <= 1) "dynasty" else "heading-$headingDepth"
        val label = (item.name ?: "").uppercase(Locale.getDefault())
        foreground.append(SvgMarkup.text(label, scale.xOf(headerInstant), headingY, headingClass))
        cursor.dynastyCount++

        if (itemBackgrounds.isNotEmpty()) {
            val bgTop = headingY - config.dynastyBackgroundTitleOffset - config.lifetimeYDiff
            val bgBottom = maxY + config.lifetimeYDiff * 3
            for (bg in itemBackgrounds) {
                drawing.backgroundEvents.draw(bg, bgTop, bgBottom, backgroundMin)
            }
        }
        backgroundMin.append(childBg)
        return SubtreeSpan(headingY - config.dynastyBackgroundTitleOffset, maxY)
    }

    private fun firstDescendantInstant(item: TimelineItem): com.tdn.timeline.util.TimelineInstant? {
        for (child in item.children) {
            val kind = child.effectiveDraw(DrawKind.HEADING)
            if (kind == DrawKind.BACKGROUND) continue
            if (kind == DrawKind.BAR) {
                val found = child.firstTitleStart() ?: child.effectiveTimespan()?.start
                if (found != null) return found
            } else {
                val found = child.headerStart ?: child.timespan?.start ?: firstDescendantInstant(child)
                if (found != null) return found
            }
        }
        return null
    }

    /** Deeper headings sit a little closer to their children, down to a minimum gap of 16. */
    private fun headingSpacing(depth: Int): Int {
        if (depth <= 1) return config.dynastyDiff
        return maxOf(16, config.dynastyDiff - (depth - 1) * 2)
    }
}
