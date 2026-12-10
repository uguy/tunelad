package org.tunelad.infrastructure;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LimitPolicyTest {

	@Test
	void per_minute_is_a_burst_refilled_fully_every_minute() {
		assertThat(LimitPolicy.perMinute(30)).isEqualTo(new LimitPolicy(30, 30, Duration.ofMinutes(1)));
	}

	@Test
	void capacity_refill_and_period_must_be_positive() {
		assertThatThrownBy(() -> new LimitPolicy(0, 1, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LimitPolicy(1, 0, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LimitPolicy(1, 1, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LimitPolicy(1, 1, Duration.ofSeconds(-1))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LimitPolicy(1, 1, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> LimitPolicy.perMinute(0)).isInstanceOf(IllegalArgumentException.class);
	}
}
