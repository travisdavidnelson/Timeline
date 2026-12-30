package com.tdn.timeline

/** A horizontal band of the timeline, filled from one or more comma-separated history resources. */
class Channel {
    var name: String? = null

    var resources: String? = null

    override fun toString(): String = "$name $resources"
}
