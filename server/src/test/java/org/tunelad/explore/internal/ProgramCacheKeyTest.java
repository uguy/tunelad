package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProgramCacheKeyTest {

	@Test
	void spacing_and_case_do_not_change_the_key() {
		assertThat(ProgramCacheKey.of("  Top   Tunes\n of 2025 ", "v1")).isEqualTo(ProgramCacheKey.of("top tunes of 2025", "v1"));
	}

	@Test
	void another_text_or_another_prompt_version_changes_the_key() {
		var key = ProgramCacheKey.of("top tunes", "v1");

		assertThat(ProgramCacheKey.of("top artists", "v1")).isNotEqualTo(key);
		assertThat(ProgramCacheKey.of("top tunes", "v2")).isNotEqualTo(key);
	}

	@Test
	void the_text_and_the_version_cannot_be_shifted_into_each_other() {
		assertThat(ProgramCacheKey.of("a", "bc")).isNotEqualTo(ProgramCacheKey.of("ab", "c"));
	}

	@Test
	void the_key_is_a_sha_256_in_hexadecimal() {
		assertThat(ProgramCacheKey.of("x", "v1").hash()).matches("[0-9a-f]{64}");
	}
}
