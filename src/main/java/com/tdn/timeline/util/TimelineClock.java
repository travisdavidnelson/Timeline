package com.tdn.timeline.util;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.Objects;
import java.util.TimeZone;

/**
 * Supplies the time used to generate timelines.
 *
 * Normal generation uses the system clock. A temporary clock override is process-wide,
 * so it must only be used when no other timeline is being generated concurrently.
 */
public final class TimelineClock {

	private static volatile Clock overrideClock;

	private TimelineClock() {
	}

	public static Calendar calendar() {
		Clock clock = overrideClock;
		if (clock == null) {
			return Calendar.getInstance();
		}
		Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone(clock.getZone()));
		calendar.setTimeInMillis(clock.millis());
		return calendar;
	}

	/**
	 * Uses the given clock until the returned scope is closed.
	 * Closing the scope restores the previous clock and current-date value.
	 */
	public static Scope useClock(Clock clock) {
		Objects.requireNonNull(clock, "clock");
		LocalDateTime now = LocalDateTime.now(clock);
		TimelineInstant currentDate = TimeUtilities.getInstant(
				now.getYear(), now.getMonthValue(), now.getDayOfMonth());
		Scope scope = new Scope(overrideClock, TimelineInstant.NOW);
		TimelineInstant.NOW = currentDate;
		overrideClock = clock;
		return scope;
	}

	public static final class Scope implements AutoCloseable {
		private final Clock previousClock;
		private final TimelineInstant previousNow;
		private boolean closed;

		private Scope(Clock previousClock, TimelineInstant previousNow) {
			this.previousClock = previousClock;
			this.previousNow = previousNow;
		}

		@Override
		public void close() {
			if (!closed) {
				overrideClock = previousClock;
				TimelineInstant.NOW = previousNow;
				closed = true;
			}
		}
	}
}
