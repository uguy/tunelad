package org.tunelad.infrastructure;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatisticsLimitTest {

	@Test
	void a_non_positive_limit_is_one() {
		assertThat(StatisticsLimit.clamp(0)).isEqualTo(1);
		assertThat(StatisticsLimit.clamp(-7)).isEqualTo(1);
		assertThat(StatisticsLimit.clamp(Integer.MIN_VALUE)).isEqualTo(1);
	}

	@Test
	void a_limit_above_fifty_is_fifty() {
		assertThat(StatisticsLimit.clamp(51)).isEqualTo(50);
		assertThat(StatisticsLimit.clamp(Integer.MAX_VALUE)).isEqualTo(50);
	}

	@Test
	void a_limit_in_range_is_kept() {
		assertThat(StatisticsLimit.clamp(1)).isEqualTo(1);
		assertThat(StatisticsLimit.clamp(20)).isEqualTo(20);
		assertThat(StatisticsLimit.clamp(50)).isEqualTo(50);
	}
}
