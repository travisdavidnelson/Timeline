package com.tdn.timeline

import com.google.gson.annotations.SerializedName
import java.util.TreeMap


/** Layout settings for a timeline, read from the project's JSON file. */
class TimelineConfig : TimelineEvent() {
    var defaultPersonStyle: String? = null
    var pixelsPerYear: Int = 0
    var heightInPixels: Int = 0
    @SerializedName("xStart")
    var horizontalStart: Int = 0
    var yTimelineStart: Int = 0
    var majorTickHalfLength: Int = 0
    var minorTickHalfLength: Int = 0
    var tickHalfLength: Int = 0
    var dynastyStart: Int = 0
    var dynastyBackgroundTitleOffset: Int = 0
    var dynastyDiff: Int = 0
    var lifetimeYDiff: Int = 0
    var fontSize: Int = 0
    var fateWidth: Int = 0
    var channelXOffset: Int = 0
    var channelYOffset: Int = 0
    var approximateYearBackgroundAdjustment: Int = 0
    var approximateYearPersonAdjustment: Int = 0
    var approximateYearTitleAdjustment: Int = 0

    /**
     * The fade used when startApproximate or endApproximate is true.
     * A duration string such as "25y". When absent, true keeps the previous fade,
     * which covers 10% of the drawn bar rather than a fixed length of time.
     */
    var approximateDuration: String? = null

    /** The configured default fade, or null when true should keep the previous fade. */
    fun defaultApproximation(): Approximation.Duration? {
        val text = approximateDuration ?: return null
        val days = Approximation.parseDurationDays(text) ?: return null
        return Approximation.Duration(days, text.trim())
    }

    var importanceHeights: MutableMap<String, Int> = TreeMap()
    var importanceYOffsets: MutableMap<String, Int> = TreeMap()
    var importanceXOffsets: MutableMap<String, Int> = TreeMap()

    var majorTickYears: Int = 100
    var minorTickYears: Int = 10
    var topYearOffset: Int = 10
    var bottomYearOffset: Int = 40

    /** The bar height for an importance, or null (after a warning) if none is configured. */
    fun getHeight(importance: String?): Int? =
        lookup(importanceHeights, importance, "No height for importance ")

    /** The label's vertical offset for an importance, or null (after a warning) if none is configured. */
    fun getYOffset(importance: String?): Int? =
        lookup(importanceYOffsets, importance, "No y offset for importance ")

    /** The label's horizontal offset for an importance, or null (after a warning) if none is configured. */
    fun getXOffset(importance: String?): Int? =
        lookup(importanceXOffsets, importance, "No x offset for importance ")

    private fun lookup(values: Map<String, Int>, importance: String?, warning: String): Int? {
        if (values.containsKey(importance)) {
            return values[importance]
        }
        System.err.println(warning + importance)
        return null
    }
}
