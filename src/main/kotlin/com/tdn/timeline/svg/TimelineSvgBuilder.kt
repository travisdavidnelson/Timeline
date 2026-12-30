package com.tdn.timeline.svg

import com.tdn.timeline.History
import com.tdn.timeline.Timeline
import com.tdn.timeline.TimelineEvent
import com.tdn.timeline.util.TimelineInstant
import com.tdn.util.ModelBuilder
import java.util.Locale

/**
 * Draws a [Timeline] as SVG, and wraps it in an HTML page.
 *
 * History for each channel is read from classpath resources under `history/`.
 * An error while drawing a channel is printed and the rest of that channel is skipped.
 */
class TimelineSvgBuilder(private val timeline: Timeline, cssContents: String) {

    private val config = timeline.config
    private val minDisplayInstant: TimelineInstant
    private val maxDisplayInstant: TimelineInstant
    private val scale: TimelineScale
    private val width: Int
    private val height = config.heightInPixels
    private val cursor = LayoutCursor()
    private val dynasties: DynastyRenderer
    private val backgroundEvents: BackgroundEventRenderer
    private val page: SvgPage
    private val timelineYPositions = ArrayList<Int>()
    private var svg: String? = null

    init {
        val timespan = timeline.getTimespan()!!
        minDisplayInstant = timespan.start!!
        maxDisplayInstant = timespan.getEnd()!!
        scale = TimelineScale(config.pixelsPerYear, config.horizontalStart, minDisplayInstant)
        width = 2 * config.horizontalStart + scale.widthOf(minDisplayInstant.getDifferenceInDays(maxDisplayInstant))
        println("Width is $width pixels")
        println("Timeline height is $height pixels")
        cursor.dynastyStart = config.yTimelineStart + config.dynastyStart
        dynasties = DynastyRenderer(timeline, scale, cursor)
        backgroundEvents = BackgroundEventRenderer(timeline, scale, cursor)
        page = SvgPage(timeline, cssContents, width, height)
    }

    fun toHTML(): String = page.html()

    fun toSVG(): String {
        svg?.let { return it }

        val foreground = StringBuilder()
        val timelineLines = StringBuilder()
        val backgroundMin = StringBuilder()
        val backgroundMid = StringBuilder()
        val backgroundMax = StringBuilder()

        timelineLines.append(horizontalLine(config.yTimelineStart))
        timelineYPositions.add(config.yTimelineStart)
        var channelStart = config.yTimelineStart + config.dynastyStart
        for (channel in timeline.channels) {
            try {
                println("  adding channel $channel")
                val channelBackgroundEvents = ArrayList<TimelineEvent>()
                for (resource in channel.resources!!.split(",")) {
                    println("  processing resource $resource")
                    val history = ModelBuilder<History>().deserialize(History::class.java, "history/$resource.json")
                    println("  adding history $history")

                    timelineLines.append(horizontalLine(channelStart))
                    drawHistory(history!!, channelStart, foreground, backgroundMin)
                    collectChannelBackgroundEvents(history, channelBackgroundEvents, backgroundMin)
                }

                for (backgroundEvent in channelBackgroundEvents) {
                    println("  adding backgroundEvent $backgroundEvent")
                    backgroundEvents.draw(backgroundEvent, channelStart, cursor.maxLifetimeYEnd + config.dynastyDiff, true, backgroundMid)
                }

                val textYStart = cursor.maxLifetimeYEnd - config.channelYOffset
                foreground.append(SvgMarkup.text(channel.name!!.uppercase(Locale.getDefault()), config.channelXOffset, textYStart, "channel"))
                channelStart = cursor.maxLifetimeYEnd + config.dynastyDiff
                timelineYPositions.add(channelStart)
                cursor.channelCount++
            } catch (e: Exception) {
                System.err.println("Caught exception processing channel $channel")
                e.printStackTrace()
            }
        }

        val bottomY = cursor.maxLifetimeYEnd + config.dynastyDiff
        cursor.dynastyStart = bottomY
        timelineLines.append(horizontalLine(bottomY))
        timelineLines.append(horizontalLine(bottomY))
        timelineLines.append(
            TimelineGrid(
                config, minDisplayInstant, maxDisplayInstant, timelineYPositions,
                scale::xOf, config.majorTickHalfLength, config.minorTickHalfLength, config.tickHalfLength,
            ).draw(),
        )

        for (backgroundEvent in timeline.backgroundEvents) {
            backgroundEvents.draw(backgroundEvent, config.yTimelineStart, bottomY, true, backgroundMax)
        }

        val result = page.svgDocument(
            backgroundMax.toString(), backgroundMid.toString(), backgroundMin.toString(),
            timelineLines.toString(), foreground.toString(),
        )
        svg = result
        cursor.printSummary()
        return result
    }

    private fun drawHistory(history: History, channelStart: Int, foreground: StringBuilder, backgroundMin: StringBuilder) {
        for (series in history.dynastyGroups) {
            if (!history.stackable) {
                cursor.dynastyStart = if (!series.pageBreak) {
                    cursor.nextPersonYStart
                } else {
                    channelStart + config.dynastyBackgroundTitleOffset
                }
            }
            dynasties.drawGroup(series, foreground)
        }
    }

    private fun collectChannelBackgroundEvents(history: History, channelBackgroundEvents: MutableList<TimelineEvent>, backgroundMin: StringBuilder) {
        channelBackgroundEvents.addAll(history.backgroundEvents)
        for (dynastyGroup in history.dynastyGroups) {
            channelBackgroundEvents.addAll(dynastyGroup.backgroundEvents)
            for (dynasty in dynastyGroup.dynasties) {
                val lastPerson = DynastyRenderer.lastPersonOf(dynasty)
                val backgroundYStart = dynasty.yStart - config.dynastyBackgroundTitleOffset - config.lifetimeYDiff
                val yEnd = lastPerson.yStart + lastPerson.height + config.lifetimeYDiff
                val backgroundYEnd = yEnd + config.lifetimeYDiff * 2
                for (backgroundEvent in dynasty.backgroundEvents) {
                    backgroundEvents.draw(backgroundEvent, backgroundYStart, backgroundYEnd, true, backgroundMin)
                }
            }
        }
    }

    private fun horizontalLine(y: Int): String =
        SvgMarkup.horizontalLine(y, scale.xOf(minDisplayInstant), scale.xOf(maxDisplayInstant), "timeline")

    companion object {
        const val FADE_IN_MASK = "fadeInMask"
        const val FADE_OUT_MASK = "fadeOutMask"
        const val FADE_IN_OUT_MASK = "fadeInOutMask"
    }
}
