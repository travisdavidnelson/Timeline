package com.tdn.timeline.svg

import com.tdn.timeline.TimelineItem
import java.util.Locale

/**
 * Layout rules of the legacy fixed-level format, kept exactly as the original renderer had them
 * so existing timelines draw the same.
 *
 * A legacy channel holds histories, a history holds dynasty groups, a group holds dynasties,
 * and a dynasty holds people. Placement depends on the legacy `stackable`, `pageBreak` and
 * `mark` flags, and backgrounds of a history and its groups are collected for the channel.
 */
internal class LegacyLayoutRenderer(private val drawing: ItemDrawing) {
    private val config = drawing.config
    private val cursor = drawing.cursor
    private val scale = drawing.scale

    fun drawHistory(
        history: TimelineItem,
        channelStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
        channelBackgrounds: MutableList<TimelineItem>,
    ): SubtreeSpan? {
        println("  adding history $history")
        val stackable = history.legacy?.stackable == true
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (series in history.children) {
            if (!stackable) {
                val pageBreak = series.legacy?.pageBreak ?: true
                cursor.dynastyStart = if (!pageBreak) {
                    cursor.nextPersonYStart
                } else {
                    channelStart + config.dynastyBackgroundTitleOffset
                }
            }
            val span = drawDynastyGroup(series, foreground, backgroundMin)
            if (span != null) {
                minY = minOf(minY, span.minY)
                maxY = maxOf(maxY, span.maxY)
            }
        }
        channelBackgrounds.addAll(history.backgroundEvents)
        for (series in history.children) {
            channelBackgrounds.addAll(series.backgroundEvents)
        }
        return if (minY <= maxY) SubtreeSpan(minY, maxY) else null
    }

    private fun drawDynastyGroup(
        group: TimelineItem,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
    ): SubtreeSpan? {
        cursor.nextPersonYStart = cursor.dynastyStart
        var markYStart = cursor.nextPersonYStart + config.dynastyDiff
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (dynasty in group.children) {
            if (dynasty.legacy?.mark == true) {
                markYStart = cursor.nextPersonYStart + config.dynastyDiff
            }
            val span = drawDynasty(dynasty, markYStart, foreground, backgroundMin)
            if (span != null) {
                minY = minOf(minY, span.minY)
                maxY = maxOf(maxY, span.maxY)
            }
        }
        return if (minY <= maxY) SubtreeSpan(minY, maxY) else null
    }

    private fun drawDynasty(
        dynasty: TimelineItem,
        markYStart: Int,
        foreground: StringBuilder,
        backgroundMin: StringBuilder,
    ): SubtreeSpan? {
        println("  adding dynasty $dynasty")
        val pageBreak = dynasty.legacy?.pageBreak == true
        val dynastyYStart = if (pageBreak) markYStart else cursor.nextPersonYStart + config.dynastyDiff
        cursor.dynastyStart = dynastyYStart
        cursor.nextPersonYStart = dynastyYStart
        var headerInstant = dynasty.headerStart
        val textYStart = cursor.nextPersonYStart
        cursor.nextPersonYStart += config.lifetimeYDiff

        var lowestPersonYStart = Int.MIN_VALUE
        var lowestPersonHeight = 0
        for (person in dynasty.children) {
            if (person.legacy?.pageBreak == true) {
                cursor.nextPersonYStart = textYStart + config.lifetimeYDiff
            }
            val personY = cursor.nextPersonYStart
            if (headerInstant == null) {
                headerInstant = person.firstTitleStart() ?: person.effectiveTimespan()?.start
            }
            val personSpan = drawing.bars.drawBar(person, textYStart + config.lifetimeYDiff, foreground, backgroundMin, isLegacyPerson = true)
            if (personSpan != null && personY > lowestPersonYStart) {
                lowestPersonYStart = personY
                lowestPersonHeight = personSpan.maxY - personSpan.minY
            }
        }

        val label = (dynasty.name ?: "").uppercase(Locale.getDefault())
        foreground.append(SvgMarkup.text(label, scale.xOf(headerInstant), textYStart, "dynasty"))
        drawing.usedHeadingDepths.add(1)
        cursor.dynastyCount++

        if (lowestPersonYStart > Int.MIN_VALUE) {
            val yEnd = lowestPersonYStart + lowestPersonHeight + config.lifetimeYDiff
            cursor.nextPersonYStart = yEnd
            val backgroundYStart = dynastyYStart - config.dynastyBackgroundTitleOffset - config.lifetimeYDiff
            val backgroundYEnd = yEnd + config.lifetimeYDiff * 2
            for (bg in dynasty.backgroundEvents) {
                drawing.backgroundEvents.draw(bg, backgroundYStart, backgroundYEnd, backgroundMin)
            }
            return SubtreeSpan(dynastyYStart, lowestPersonYStart + lowestPersonHeight)
        }
        return SubtreeSpan(dynastyYStart, dynastyYStart)
    }
}
