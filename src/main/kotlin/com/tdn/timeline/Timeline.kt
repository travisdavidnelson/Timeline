package com.tdn.timeline

/** A timeline project: its display range, configuration and channels. */
class Timeline : TimelineEvent() {
    var id: String? = null

    var author: String? = "Travis David Nelson"

    var config: TimelineConfig = TimelineConfig()

    var channels: MutableList<Channel> = ArrayList()
}
