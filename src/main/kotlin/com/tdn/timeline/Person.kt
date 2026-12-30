package com.tdn.timeline

import com.tdn.timeline.util.TimelineInstant

/** A person, drawn as a bar covering their lifetime, with titles and other events on top. */
class Person : TimelineEvent() {
    var importance: String? = MINOR

    var fate: String? = null

    var titles: MutableList<TimelineEvent> = ArrayList()

    var foregroundEvents: MutableList<TimelineEvent> = ArrayList()

    fun getFirstTitleStart(): TimelineInstant? =
        if (titles.isNotEmpty()) titles[0].getTimespan()!!.start else null

    /** The person's timespan, inferred from titles and foreground events if not given. */
    override fun getTimespan(): Timespan? {
        var result = super.getTimespan()
        if (result == null) {
            result = inferTimespan()
            setTimespan(result)
        }
        return result
    }

    private fun inferTimespan(): Timespan {
        var earliest: TimelineInstant? = null
        var latest: TimelineInstant? = null
        var longestDuration = 0L
        for (events in listOf(titles, foregroundEvents)) {
            for (event in events) {
                val span = event.getTimespan()!!
                val start = span.start
                if (earliest == null || earliest.isAfter(start!!)) {
                    earliest = start
                }
                val end = span.getEnd()
                if (latest == null || latest.isBefore(end!!)) {
                    latest = end
                }
                val duration = span.getDuration()
                if (longestDuration == 0L || duration > longestDuration) {
                    longestDuration = duration
                }
            }
        }
        return Timespan().apply {
            start = earliest
            setEnd(latest)
            durationDays = longestDuration
        }
    }

    companion object {
        const val TRANSFORMATIONAL = "transformational"
        const val MAJOR = "major"
        const val SEMI_MAJOR = "semimajor"
        const val MINOR = "minor"
        const val PETTY = "petty"
    }
}
