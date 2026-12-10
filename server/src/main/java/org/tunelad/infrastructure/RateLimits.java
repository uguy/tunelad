package org.tunelad.infrastructure;

import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Outbound port for limits shared by every instance: one token taken per call from the bucket kept under a key. The
 * answer is a {@link Decision}; a limiter that cannot be reached errors with {@link RateLimitUnavailableException},
 * so each caller chooses to fail closed (answer 503) or open.
 */
public interface RateLimits {

	/** Takes one token from the bucket of {@code key}, created full on first use. */
	Mono<Decision> tryConsume(String key, LimitPolicy policy);

	/** {@code retryAfter} is {@link Duration#ZERO} when allowed, else the exact time until a token is available. */
	record Decision(boolean allowed, Duration retryAfter) {
	}
}
