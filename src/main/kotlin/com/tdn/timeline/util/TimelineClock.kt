package com.tdn.timeline.util

import java.time.Clock
import java.time.LocalDateTime
import java.util.Calendar
import java.util.TimeZone

/**
 * Supplies the time used to generate timelines.
 *
 * Normal generation uses the system clock. A temporary clock override is process-wide,
 * so it must only be used when no other timeline is being generated concurrently.
 */
object TimelineClock {

    @Volatile
    private var overrideClock: Clock? = null

    @JvmStatic
    fun calendar(): Calendar {
        val clock = overrideClock ?: return Calendar.getInstance()
        return Calendar.getInstance(TimeZone.getTimeZone(clock.zone)).apply {
            timeInMillis = clock.millis()
        }
    }

    /**
     * Uses the given clock until the returned scope is closed.
     * Closing the scope restores the previous clock and current-date value.
     */
    @JvmStatic
    fun useClock(clock: Clock): Scope {
        val now = LocalDateTime.now(clock)
        val currentDate = TimeUtilities.getInstant(now.year, now.monthValue, now.dayOfMonth)
        val scope = Scope(overrideClock, TimelineInstant.NOW)
        TimelineInstant.NOW = currentDate
        overrideClock = clock
        return scope
    }

    class Scope internal constructor(
        private val previousClock: Clock?,
        private val previousNow: TimelineInstant,
    ) : AutoCloseable {
        private var closed = false

        override fun close() {
            if (!closed) {
                overrideClock = previousClock
                TimelineInstant.NOW = previousNow
                closed = true
            }
        }
    }
}
