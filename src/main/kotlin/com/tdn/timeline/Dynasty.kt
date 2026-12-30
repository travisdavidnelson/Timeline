package com.tdn.timeline

import com.tdn.timeline.util.TimelineInstant

/** A sequence of people drawn together under one label. */
class Dynasty : TimelineEvent() {
    var people: MutableList<Person> = ArrayList()

    /** Where the dynasty label starts, if not taken from the first person. */
    var headerStart: TimelineInstant? = null

    fun getFirstPerson(): Person? = people.firstOrNull()
}
