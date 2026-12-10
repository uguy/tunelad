package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProgramCachesTest {

	private final ProgramCache port = mock(ProgramCache.class);
	private final ProgramCaches caches = new ProgramCaches(port, "v1");

	private static Question queued(String repairOf) {
		return Question.queued("q1", "a1", "Top  Tunes?", Instant.now(), repairOf);
	}

	@Test
	void an_answered_first_round_question_is_cached_under_its_normalised_key() {
		when(port.put(any(), any())).thenReturn(Mono.empty());

		StepVerifier.create(caches.remember(queued(null).answered("root = Stack([])"))).verifyComplete();

		verify(port).put(ProgramCacheKey.of("top tunes?", "v1"), "root = Stack([])");
	}

	@Test
	void a_repair_is_not_cached() {
		StepVerifier.create(caches.remember(queued("q0").answered("root = Stack([])"))).verifyComplete();

		verify(port, never()).put(any(), any());
	}

	@Test
	void a_question_that_is_not_answered_is_not_cached() {
		StepVerifier.create(caches.remember(queued(null).with(QuestionState.FAILED))).verifyComplete();
		StepVerifier.create(caches.remember(queued(null))).verifyComplete();

		verify(port, never()).put(any(), any());
	}

	@Test
	void repairing_a_question_evicts_its_entry() {
		when(port.evict(any())).thenReturn(Mono.empty());

		StepVerifier.create(caches.forget(queued(null))).verifyComplete();

		verify(port).evict(ProgramCacheKey.of("top tunes?", "v1"));
	}

	@Test
	void a_hit_is_returned_and_a_miss_is_empty() {
		when(port.get(ProgramCacheKey.of("top tunes?", "v1"))).thenReturn(Mono.just("p"));
		when(port.get(ProgramCacheKey.of("other", "v1"))).thenReturn(Mono.empty());

		StepVerifier.create(caches.find(" TOP tunes?")).expectNext("p").verifyComplete();
		StepVerifier.create(caches.find("other")).verifyComplete();
	}
}
