package org.tunelad.explore.internal;

import lombok.extern.slf4j.Slf4j;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import org.tunelad.infrastructure.RateLimits;
import org.tunelad.infrastructure.TooManyRequestsException;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The per-Account limit on queries. It fails open: a shared store that is down must not take the Dashboards and queries
 * with it, so the outage is logged (at most once a minute) and the query goes through.
 */
@Slf4j
class QueryLimiter {

	private static final long WARN_EVERY_MILLIS = Duration.ofMinutes(1).toMillis();

	private final RateLimits limits;
	private final LimitPolicy policy;
	private final Clock clock;
	private final AtomicLong lastWarning = new AtomicLong(Long.MIN_VALUE);

	QueryLimiter(RateLimits limits, LimitPolicy policy, Clock clock) {
		this.limits = limits;
		this.policy = policy;
		this.clock = clock;
	}

	/** Completes when the Account may query; errors with {@link TooManyRequestsException} when it may not. */
	Mono<Void> check(AccountRef account) {
		return limits.tryConsume("explore-query:" + account.id(), policy)
				.onErrorResume(RateLimitUnavailableException.class, error -> {
					warn(error);
					return Mono.just(new RateLimits.Decision(true, Duration.ZERO));
				})
				.flatMap(decision -> decision.allowed() ? Mono.<Void>empty()
						: Mono.error(new TooManyRequestsException(decision.retryAfter())));
	}

	private void warn(RateLimitUnavailableException error) {
		var now = clock.millis();
		var last = lastWarning.get();
		if ((last == Long.MIN_VALUE || now - last >= WARN_EVERY_MILLIS) && lastWarning.compareAndSet(last, now)) {
			log.warn("Query rate limit store unavailable, queries are allowed meanwhile: {}", error.getMessage());
		}
	}
}
