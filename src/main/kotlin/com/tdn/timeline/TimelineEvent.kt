package com.tdn.timeline

import com.google.gson.annotations.SerializedName

/** An event or period drawn on a timeline. Most model classes extend this. */
open class TimelineEvent {
    var backgroundEvents: MutableList<TimelineEvent> = ArrayList()

    var name: String? = null

    @SerializedName("annotation")
    var annotationText: String? = null

    var style: String? = null

    var mark: Boolean = false

    var pageBreak: Boolean = false

    private var timespan: Timespan? = null

    // Layout results, filled in while drawing.
    @Transient
    var yStart: Int = 0

    @Transient
    var xStart: Int = 0

    @Transient
    var width: Int = 0

    @Transient
    var height: Int = 0

    /** The tooltip text: the event description, followed by the annotation if there is one. */
    fun getAnnotation(): String? =
        if (annotationText != null) "$this $annotationText" else toString()

    open fun getTimespan(): Timespan? = timespan

    fun setTimespan(timespan: Timespan?) {
        this.timespan = timespan
    }

    override fun toString(): String = buildString {
        append(name)
        timespan?.let { append(" ($it)") }
    }
}
