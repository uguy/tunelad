package org.tunelad.infrastructure;

import java.time.Duration;

/**
 * A token bucket: a burst of up to {@code capacity} calls, then {@code refillTokens} more every {@code refillPeriod}
 * (all at once at the end of each period, not trickled).
 */
public record LimitPolicy(long capacity, long refillTokens, Duration refillPeriod) {

	public LimitPolicy {
		if (capacity <= 0 || refillTokens <= 0) {
			throw new IllegalArgumentException("capacity and refillTokens must be positive");
		}
		if (refillPeriod == null || refillPeriod.isZero() || refillPeriod.isNegative()) {
			throw new IllegalArgumentException("refillPeriod must be positive");
		}
	}

	/** {@code capacity} calls per minute: a burst of that size, refilled fully every minute. */
	public static LimitPolicy perMinute(long capacity) {
		return new LimitPolicy(capacity, capacity, Duration.ofMinutes(1));
	}
}
