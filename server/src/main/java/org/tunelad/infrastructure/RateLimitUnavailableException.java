package org.tunelad.infrastructure;

/** The shared store behind {@link RateLimits} did not answer in time; the web layer maps it to 503. */
public class RateLimitUnavailableException extends RuntimeException {

	public RateLimitUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
