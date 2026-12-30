package com.tdn.timeline.svg

/** The vertical position reached while drawing, shared by the channel, dynasty and person drawing. */
internal class LayoutCursor {
    /** The top of the next dynasty. */
    var dynastyStart = 0

    /** The top of the next person. */
    var nextPersonYStart = 0

    /** The bottom of the lowest person drawn so far, including the gap below. */
    var maxLifetimeYEnd = 0

    /** The right edge of the previous person, used when a person has no start. */
    var lastPersonX = 0

    var channelCount = 0
    var backgroundEventCount = 0
    var dynastyCount = 0
    var peopleCount = 0

    fun printSummary() {
        println()
        println("Channels: $channelCount")
        println("Background events: $backgroundEventCount")
        println("Dynasties: $dynastyCount")
        println("People: $peopleCount")
        println()
    }
}
