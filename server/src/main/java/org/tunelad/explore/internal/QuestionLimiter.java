package org.tunelad.explore.internal;

import org.tunelad.explore.AssistantUnavailableException;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import org.tunelad.infrastructure.RateLimits;
import org.tunelad.infrastructure.TooManyRequestsException;
import reactor.core.publisher.Mono;

/**
 * The per-Account limit on Questions. Unlike the query limit it fails closed: with the store down the assistant is
 * down anyway, and an unlimited model is the thing to protect.
 */
class QuestionLimiter {

	private final RateLimits limits;
	private final LimitPolicy policy;

	QuestionLimiter(RateLimits limits, LimitPolicy policy) {
		this.limits = limits;
		this.policy = policy;
	}

	/** Completes when the Account may ask; errors with {@link TooManyRequestsException} or {@link AssistantUnavailableException}. */
	Mono<Void> check(AccountRef account) {
		return limits.tryConsume("explore-question:" + account.id(), policy)
				.onErrorMap(RateLimitUnavailableException.class,
						error -> new AssistantUnavailableException("The rate limit store is unavailable", error))
				.flatMap(decision -> decision.allowed() ? Mono.<Void>empty()
						: Mono.error(new TooManyRequestsException(decision.retryAfter())));
	}
}
