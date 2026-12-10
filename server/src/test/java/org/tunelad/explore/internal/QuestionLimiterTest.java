package org.tunelad.explore.internal;

import org.tunelad.explore.AssistantUnavailableException;
import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import org.tunelad.infrastructure.RateLimits;
import org.tunelad.infrastructure.TooManyRequestsException;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QuestionLimiterTest {

	private static final AccountRef ACCOUNT = new AccountRef("a1", "Ann", false);
	private static final LimitPolicy POLICY = new LimitPolicy(2, 2, Duration.ofHours(1));

	private final RateLimits limits = mock(RateLimits.class);
	private final QuestionLimiter limiter = new QuestionLimiter(limits, POLICY);

	@Test
	void an_allowed_question_goes_through_on_a_bucket_of_its_own() {
		when(limits.tryConsume(eq("explore-question:a1"), eq(POLICY)))
				.thenReturn(Mono.just(new RateLimits.Decision(true, Duration.ZERO)));

		StepVerifier.create(limiter.check(ACCOUNT)).verifyComplete();
	}

	@Test
	void a_refused_question_waits_whole_seconds_rounded_up() {
		when(limits.tryConsume(any(), any()))
				.thenReturn(Mono.just(new RateLimits.Decision(false, Duration.ofMillis(1_001))));

		StepVerifier.create(limiter.check(ACCOUNT))
				.expectErrorSatisfies(error -> assertThat(error).isInstanceOfSatisfying(TooManyRequestsException.class,
						e -> assertThat(e.retryAfterSeconds()).isEqualTo(2)))
				.verify();
	}

	@Test
	void a_store_that_is_down_fails_closed_as_unavailable() {
		when(limits.tryConsume(any(), any()))
				.thenReturn(Mono.error(new RateLimitUnavailableException("down", new RuntimeException())));

		StepVerifier.create(limiter.check(ACCOUNT)).expectError(AssistantUnavailableException.class).verify();
	}

	@Test
	void a_position_starts_at_one_and_zero_means_not_waiting() {
		assertThat(QuestionQueue.Position.isWaiting(0)).isFalse();
		assertThat(QuestionQueue.Position.isWaiting(1)).isTrue();
		assertThatIllegalArgumentException().isThrownBy(() -> new QuestionQueue.Position(0));
	}
}
