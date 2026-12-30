package com.tdn.timeline

/** A group of dynasties. */
class DynastyGroup : TimelineEvent() {
    var dynasties: MutableList<Dynasty> = ArrayList()

    init {
        pageBreak = true
    }
}
