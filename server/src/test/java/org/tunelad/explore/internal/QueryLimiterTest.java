package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import org.tunelad.infrastructure.RateLimits;
import org.tunelad.infrastructure.TooManyRequestsException;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QueryLimiterTest {

	private static final AccountRef ACCOUNT = new AccountRef("acc-1", "Alice", false);
	private static final LimitPolicy POLICY = new LimitPolicy(120, 60, Duration.ofMinutes(1));

	private final RateLimits limits = mock(RateLimits.class);
	private final QueryLimiter limiter = new QueryLimiter(limits, POLICY, Clock.systemUTC());

	@Test
	void an_allowed_query_goes_through_on_the_bucket_of_the_account() {
		when(limits.tryConsume(any(), any())).thenReturn(Mono.just(new RateLimits.Decision(true, Duration.ZERO)));

		limiter.check(ACCOUNT).block();

		verify(limits).tryConsume("explore-query:acc-1", POLICY);
	}

	@Test
	void a_refused_query_tells_when_to_retry_in_whole_seconds_rounded_up() {
		when(limits.tryConsume(any(), eq(POLICY))).thenReturn(Mono.just(new RateLimits.Decision(false, Duration.ofMillis(1200))));

		assertThatThrownBy(() -> limiter.check(ACCOUNT).block()).isInstanceOfSatisfying(TooManyRequestsException.class,
				e -> assertThat(e.retryAfterSeconds()).isEqualTo(2));
	}

	@Test
	void a_retry_is_never_announced_in_less_than_a_second() {
		assertThat(new TooManyRequestsException(Duration.ofMillis(10)).retryAfterSeconds()).isEqualTo(1);
		assertThat(new TooManyRequestsException(Duration.ZERO).retryAfterSeconds()).isEqualTo(1);
		assertThat(new TooManyRequestsException(Duration.ofSeconds(3)).retryAfterSeconds()).isEqualTo(3);
	}

	@Test
	void an_unavailable_store_lets_the_query_through_and_warns_once_a_minute() {
		var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(QueryLimiter.class);
		var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
		appender.start();
		logger.addAppender(appender);
		try {
			var clock = mock(Clock.class);
			when(clock.millis()).thenReturn(0L, 1_000L, 61_000L);
			var limiter = new QueryLimiter(limits, POLICY, clock);
			when(limits.tryConsume(any(), any()))
					.thenReturn(Mono.error(new RateLimitUnavailableException("down", new RuntimeException())));

			// Mono<Void>: completing without error is the permission to query
			limiter.check(ACCOUNT).block();
			limiter.check(ACCOUNT).block();
			limiter.check(ACCOUNT).block();

			assertThat(appender.list).hasSize(2);
		} finally {
			logger.detachAppender(appender);
		}
	}
}
