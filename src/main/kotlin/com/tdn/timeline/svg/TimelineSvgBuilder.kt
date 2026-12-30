package com.tdn.timeline.svg

import com.tdn.timeline.DrawKind
import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.TimelineItem
import com.tdn.timeline.util.TimelineInstant

/**
 * Draws a [TimelineItem] root as SVG, and wraps it in an HTML page.
 *
 * Referenced history files are already expanded into the [timeline] item tree during validation.
 */
class TimelineSvgBuilder(
    private val timeline: TimelineItem,
    cssContents: String,
) {
    private val config: TimelineConfig = timeline.config ?: TimelineConfig()
    private val minDisplayInstant: TimelineInstant
    private val maxDisplayInstant: TimelineInstant
    private val scale: TimelineScale
    private val width: Int
    private val height = config.heightInPixels
    private val cursor = LayoutCursor()
    private val items: ItemRenderer
    private val backgroundEvents: BackgroundEventRenderer
    private val page: SvgPage
    private val fadeDefinitions = FadeDefinitions()
    private val timelineYPositions = ArrayList<Int>()
    private var svg: String? = null

    init {
        val timespan = requireNotNull(timeline.timespan) { "Timeline has no timespan" }
        minDisplayInstant = requireNotNull(timespan.start) { "Timeline timespan has no start" }
        maxDisplayInstant = requireNotNull(timespan.getEnd()) { "Timeline timespan has no end" }
        scale = TimelineScale(config.pixelsPerYear, config.horizontalStart, minDisplayInstant)
        width = 2 * config.horizontalStart + scale.widthOf(minDisplayInstant.getDifferenceInDays(maxDisplayInstant))
        println("Width is $width pixels")
        println("Timeline height is $height pixels")
        cursor.dynastyStart = config.yTimelineStart + config.dynastyStart
        val fades = ApproximateFades(config, scale, timespan, fadeDefinitions)
        backgroundEvents = BackgroundEventRenderer(cursor, fades)
        items = ItemRenderer(config, scale, minDisplayInstant, maxDisplayInstant, cursor, fades, backgroundEvents)
        page = SvgPage(timeline, cssContents, width, height, fadeDefinitions)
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

        val looseBackgrounds = ArrayList<TimelineItem>()
        var drewLooseTopLevel = false
        for (child in timeline.children) {
            val kind = child.effectiveDraw(null)
            when (kind) {
                DrawKind.BACKGROUND -> looseBackgrounds.add(child)
                DrawKind.SECTION -> {
                    channelStart = items.drawSection(child, channelStart, timelineLines, foreground, backgroundMid, backgroundMin)
                    timelineYPositions.add(channelStart)
                }
                else -> {
                    if (!drewLooseTopLevel) {
                        timelineLines.append(horizontalLine(channelStart))
                        cursor.dynastyStart = channelStart + config.dynastyBackgroundTitleOffset
                        cursor.nextPersonYStart = cursor.dynastyStart
                        drewLooseTopLevel = true
                    }
                    items.drawTopLevelItem(
                        child, channelStart + config.dynastyBackgroundTitleOffset, channelStart,
                        foreground, backgroundMin, looseBackgrounds,
                    )
                }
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

        for (backgroundEvent in timeline.backgroundEvents + looseBackgrounds) {
            backgroundEvents.draw(backgroundEvent, config.yTimelineStart, bottomY, backgroundMax)
        }

        val result = page.svgDocument(
            backgroundMax.toString(), backgroundMid.toString(), backgroundMin.toString(),
            timelineLines.toString(), foreground.toString(),
            items.usedHeadingDepths,
        )
        svg = result
        cursor.printSummary()
        return result
    }

    private fun horizontalLine(y: Int): String =
        SvgMarkup.horizontalLine(y, scale.xOf(minDisplayInstant), scale.xOf(maxDisplayInstant), "timeline")

    companion object {
        const val FADE_IN_MASK = "fadeInMask"
        const val FADE_OUT_MASK = "fadeOutMask"
        const val FADE_IN_OUT_MASK = "fadeInOutMask"
    }
}
