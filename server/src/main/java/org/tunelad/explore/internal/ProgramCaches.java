package org.tunelad.explore.internal;

import reactor.core.publisher.Mono;

/** What is cached and when: only answered first-round Questions, and a faulty program leaves as soon as it is repaired. */
public class ProgramCaches {

	private final ProgramCache cache;
	private final String promptVersion;

	ProgramCaches(ProgramCache cache, String promptVersion) {
		this.cache = cache;
		this.promptVersion = promptVersion;
	}

	Mono<String> find(String text) {
		return cache.get(key(text));
	}

	/** A repair's program is not kept, so a program that failed once is not served twice. */
	Mono<Void> remember(Question question) {
		if (question.repairOf() != null || question.state() != QuestionState.ANSWERED || question.program() == null) {
			return Mono.empty();
		}
		return cache.put(key(question.text()), question.program());
	}

	/** Called with the Question a repair repairs. */
	Mono<Void> forget(Question repaired) {
		return cache.evict(key(repaired.text()));
	}

	private ProgramCacheKey key(String text) {
		return ProgramCacheKey.of(text, promptVersion);
	}
}
