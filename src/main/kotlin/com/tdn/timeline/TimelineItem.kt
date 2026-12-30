package com.tdn.timeline

import com.tdn.timeline.util.TimelineInstant

/** How a [TimelineItem] is drawn on the SVG canvas. */
enum class DrawKind(val jsonName: String) {
    SECTION("section"),
    HEADING("heading"),
    BAR("bar"),
    OVERLAY("overlay"),
    BACKGROUND("background"),
    GROUP("group"),
    ;

    companion object {
        fun fromJson(name: String): DrawKind? = entries.firstOrNull { it.jsonName == name }
    }
}

/** How a [TimelineItem] aligns vertically relative to its siblings. */
enum class ItemAlign(val jsonName: String) {
    START("start"),
    ;

    companion object {
        fun fromJson(name: String): ItemAlign? = entries.firstOrNull { it.jsonName == name }
    }
}

/** Original role of an item converted from the legacy fixed-level JSON format. */
enum class LegacyKind {
    CHANNEL,
    HISTORY,
    DYNASTY_GROUP,
    DYNASTY,
    PERSON,
    TITLE,
    FOREGROUND_EVENT,
    BACKGROUND_EVENT,
}

/** Internal layout flags preserved when converting legacy JSON so existing output stays identical. */
data class LegacyLayout(
    val kind: LegacyKind,
    val pageBreak: Boolean = false,
    val mark: Boolean = false,
    val stackable: Boolean = false,
)

/**
 * One unified, recursive timeline item.
 *
 * A timeline file, a section, a heading, a bar, an overlay, a background band and a hidden group
 * are all represented by [TimelineItem]. Any item may hold nested [children] and [backgroundEvents]
 * of the same type to any practical depth.
 */
data class TimelineItem(
    val name: String? = null,
    val timespan: Timespan? = null,
    val annotation: String? = null,
    val style: String? = null,
    val draw: DrawKind? = null,
    val importance: String? = null,
    val fate: String? = null,
    val headerStart: TimelineInstant? = null,
    val align: ItemAlign? = null,
    val resources: String? = null,
    val children: List<TimelineItem> = emptyList(),
    val backgroundEvents: List<TimelineItem> = emptyList(),
    val id: String? = null,
    val author: String? = null,
    val config: TimelineConfig? = null,
    val legacy: LegacyLayout? = null,
) {
    /** Decides how this item is drawn when it appears inside [parentDraw]. */
    fun effectiveDraw(parentDraw: DrawKind?): DrawKind = when {
        draw != null -> draw
        parentDraw == DrawKind.BAR || parentDraw == DrawKind.OVERLAY -> DrawKind.OVERLAY
        timespan != null -> DrawKind.BAR
        else -> DrawKind.HEADING
    }

    /**
     * This item's timespan, or one inferred from its descendants when none was given directly.
     * Returns null if neither this item nor any descendant has a timespan.
     */
    fun effectiveTimespan(): Timespan? = timespan ?: inferTimespan()

    /** The start instant of the first title/overlay child, used for heading placement. */
    fun firstTitleStart(): TimelineInstant? =
        children.firstOrNull { child ->
            val lk = child.legacy?.kind
            if (lk != null) lk == LegacyKind.TITLE else child.effectiveDraw(DrawKind.BAR) == DrawKind.OVERLAY
        }?.timespan?.start

    /** The tooltip text: the item description, followed by [annotation] if present. */
    fun tooltipText(resolvedSpan: Timespan? = timespan): String {
        val base = buildString {
            append(name)
            resolvedSpan?.let { append(" ($it)") }
        }
        return if (annotation != null) "$base $annotation" else base
    }

    override fun toString(): String = buildString {
        append(name)
        timespan?.let { append(" ($it)") }
    }

    private fun inferTimespan(): Timespan? {
        var earliest: TimelineInstant? = null
        var latest: TimelineInstant? = null
        var longestDuration = 0L
        var found = false

        fun collect(items: List<TimelineItem>) {
            for (child in items) {
                val span = child.timespan
                if (span != null) {
                    found = true
                    val start = span.start
                    val currentEarliest = earliest
                    if (start != null && (currentEarliest == null || currentEarliest.isAfter(start))) {
                        earliest = start
                    }
                    val end = span.getEnd()
                    val currentLatest = latest
                    if (end != null && (currentLatest == null || currentLatest.isBefore(end))) {
                        latest = end
                    }
                    val duration = span.getDuration()
                    if (longestDuration == 0L || duration > longestDuration) {
                        longestDuration = duration
                    }
                }
                collect(child.children)
            }
        }

        collect(children)
        if (!found) return null
        return Timespan().apply {
            start = earliest
            setEnd(latest)
            durationDays = longestDuration
        }
    }

    companion object {
        const val DEFAULT_AUTHOR = "Travis David Nelson"
        const val TRANSFORMATIONAL = "transformational"
        const val MAJOR = "major"
        const val SEMI_MAJOR = "semimajor"
        const val MINOR = "minor"
        const val PETTY = "petty"
    }
}
