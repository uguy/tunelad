package org.tunelad.explore.internal;

import org.tunelad.explore.AssistantUnavailableException;
import reactor.core.publisher.Mono;

/** Outbound port: where Questions are kept, shared by every instance. Errors are {@link AssistantUnavailableException}. */
public interface Questions {

	/** Stores the Question, whole, and restarts its time to live. */
	Mono<Void> save(Question question);

	/** Empty when the id is unknown or its time to live passed (a store restart empties it as well). */
	Mono<Question> find(String id);

	/**
	 * Stores the Question unless it is {@code CANCELLED} meanwhile, so that a worker finishing late never undoes a
	 * cancel. Answers whether it was stored.
	 */
	Mono<Boolean> saveUnlessCancelled(Question question);
}
