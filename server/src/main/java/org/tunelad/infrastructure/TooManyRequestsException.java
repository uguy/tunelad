package org.tunelad.infrastructure;

import java.time.Duration;

/** The caller used up its limit: answered with 429 Too Many Requests and a {@code Retry-After} header. */
public class TooManyRequestsException extends RuntimeException {

	private final Duration retryAfter;

	public TooManyRequestsException(Duration retryAfter) {
		super("Too many requests");
		this.retryAfter = retryAfter;
	}

	/** Whole seconds to wait, rounded up so that the retry is never early, and at least 1. */
	public long retryAfterSeconds() {
		return Math.max(1, (retryAfter.toMillis() + 999) / 1000);
	}
}
