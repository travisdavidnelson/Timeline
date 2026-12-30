package com.tdn.timeline.svg

import com.tdn.timeline.TimelineConfig
import com.tdn.timeline.TimelineItem
import com.tdn.timeline.util.TimelineInstant

/** The vertical extent of a drawn subtree, used to place the background bands behind it. */
internal data class SubtreeSpan(val minY: Int, val maxY: Int)

/**
 * Drawing state shared by the section, legacy-layout, recursive-layout and bar renderers:
 * the config, scale, layout cursor and the heading depths used so far.
 */
internal class ItemDrawing(
    val config: TimelineConfig,
    val scale: TimelineScale,
    val minDisplayInstant: TimelineInstant,
    val maxDisplayInstant: TimelineInstant,
    val cursor: LayoutCursor,
    val backgroundEvents: BackgroundEventRenderer,
    val bars: BarRenderer,
) {
    /** Heading depths drawn in this timeline (1 = dynasty, 2 = heading-2, ...). */
    val usedHeadingDepths: MutableSet<Int> = LinkedHashSet()

    lateinit var recursive: RecursiveLayoutRenderer

    fun horizontalLine(y: Int): String =
        SvgMarkup.horizontalLine(y, scale.xOf(minDisplayInstant), scale.xOf(maxDisplayInstant), "timeline")
}
