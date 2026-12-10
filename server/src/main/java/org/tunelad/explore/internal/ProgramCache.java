package org.tunelad.explore.internal;

import reactor.core.publisher.Mono;

/** Generated programs by key. A broken store never fails a Question here: the cache is skipped. */
public interface ProgramCache {

	/** Empty when absent, and when the store cannot be reached. */
	Mono<String> get(ProgramCacheKey key);

	Mono<Void> put(ProgramCacheKey key, String program);

	Mono<Void> evict(ProgramCacheKey key);
}
