package org.tunelad.infrastructure.ratelimit;

import io.lettuce.core.RedisURI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.tunelad.RedisContainerDefinition;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import reactor.test.StepVerifier;

import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The limiter against the shared Valkey, without the Spring application: only the adapter and its own clients. */
class Bucket4jRateLimitsIT {

	private static final Duration TIMEOUT = Duration.ofSeconds(2);

	private static GenericContainer<?> valkey;

	private final List<Bucket4jRateLimits> opened = new ArrayList<>();

	@BeforeAll
	static void shared_valkey() {
		valkey = new RedisContainerDefinition().valkeyContainer();
		// Idempotent: a no-op when another test of this JVM already started the shared container
		valkey.start();
	}

	@AfterEach
	void close_clients() {
		opened.forEach(Bucket4jRateLimits::close);
	}

	private Bucket4jRateLimits limiter() {
		return limiter(valkey.getMappedPort(RedisContainerDefinition.PORT));
	}

	private Bucket4jRateLimits limiter(int port) {
		var limits = new Bucket4jRateLimits(RedisURI.create(valkey.getHost(), port), TIMEOUT);
		opened.add(limits);
		return limits;
	}

	private static String key() {
		return "it:" + UUID.randomUUID();
	}

	@Test
	void a_burst_up_to_the_capacity_is_allowed_then_refused_with_a_wait() {
		var limits = limiter();
		var key = key();
		var policy = new LimitPolicy(3, 3, Duration.ofMinutes(1));

		for (int i = 0; i < 3; i++) {
			StepVerifier.create(limits.tryConsume(key, policy))
					.assertNext(decision -> {
						assertThat(decision.allowed()).isTrue();
						assertThat(decision.retryAfter()).isZero();
					})
					.verifyComplete();
		}

		StepVerifier.create(limits.tryConsume(key, policy))
				.assertNext(decision -> {
					assertThat(decision.allowed()).isFalse();
					assertThat(decision.retryAfter()).isPositive().isLessThanOrEqualTo(policy.refillPeriod());
				})
				.verifyComplete();
	}

	@Test
	void keys_are_independent() {
		var limits = limiter();
		var policy = new LimitPolicy(1, 1, Duration.ofMinutes(1));
		var first = key();

		StepVerifier.create(limits.tryConsume(first, policy)).expectNextMatches(d -> d.allowed()).verifyComplete();
		StepVerifier.create(limits.tryConsume(first, policy)).expectNextMatches(d -> !d.allowed()).verifyComplete();
		StepVerifier.create(limits.tryConsume(key(), policy)).expectNextMatches(d -> d.allowed()).verifyComplete();
	}

	@Test
	void two_instances_share_one_bucket() {
		var one = limiter();
		var other = limiter();
		var key = key();
		var policy = new LimitPolicy(2, 2, Duration.ofMinutes(1));

		StepVerifier.create(one.tryConsume(key, policy)).expectNextMatches(d -> d.allowed()).verifyComplete();
		StepVerifier.create(other.tryConsume(key, policy)).expectNextMatches(d -> d.allowed()).verifyComplete();
		StepVerifier.create(one.tryConsume(key, policy)).expectNextMatches(d -> !d.allowed()).verifyComplete();
	}

	@Test
	void tokens_come_back_after_the_refill_period() {
		var limits = limiter();
		var key = key();
		var policy = new LimitPolicy(1, 1, Duration.ofSeconds(1));

		StepVerifier.create(limits.tryConsume(key, policy)).expectNextMatches(d -> d.allowed()).verifyComplete();
		StepVerifier.create(limits.tryConsume(key, policy)).expectNextMatches(d -> !d.allowed()).verifyComplete();

		org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
				StepVerifier.create(limits.tryConsume(key, policy)).expectNextMatches(d -> d.allowed()).verifyComplete());
	}

	@Test
	void an_unreachable_valkey_fails_fast_instead_of_hanging() throws Exception {
		int unused;
		try (var socket = new ServerSocket(0)) {
			unused = socket.getLocalPort();
		}
		var limits = limiter(unused);

		StepVerifier.create(limits.tryConsume(key(), LimitPolicy.perMinute(1)))
				.expectError(RateLimitUnavailableException.class)
				.verify(TIMEOUT.multipliedBy(3));
	}
}
