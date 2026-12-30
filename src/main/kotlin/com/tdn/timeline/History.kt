package com.tdn.timeline

/** The contents of one history file, drawn as part of a channel. */
class History : TimelineEvent() {
    var stackable: Boolean = false

    var dynastyGroups: MutableList<DynastyGroup> = ArrayList()
}
