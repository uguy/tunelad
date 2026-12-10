package org.tunelad.infrastructure.ratelimit;

import io.github.bucket4j.ConsumptionProbe;
import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.RateLimits.Decision;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class Bucket4jRateLimitsTest {

	@Test
	void a_consumed_token_is_allowed_without_waiting() {
		assertThat(Bucket4jRateLimits.toDecision(ConsumptionProbe.consumed(4, 0)))
				.isEqualTo(new Decision(true, Duration.ZERO));
	}

	@Test
	void a_refused_call_waits_for_the_next_refill_not_for_a_full_bucket() {
		var probe = ConsumptionProbe.rejected(0, Duration.ofSeconds(7).toNanos(), Duration.ofSeconds(60).toNanos());

		assertThat(Bucket4jRateLimits.toDecision(probe)).isEqualTo(new Decision(false, Duration.ofSeconds(7)));
	}
}
