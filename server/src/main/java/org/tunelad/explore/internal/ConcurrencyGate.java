package org.tunelad.explore.internal;

import reactor.core.publisher.Mono;

/**
 * Outbound port: the global limit on Questions answering at once (the model endpoint is one) and the rule of one
 * running Question per Account. A lease expires on its own if its holder dies, and the holder renews it while it works.
 */
public interface ConcurrencyGate {

	enum Outcome {
		ACQUIRED, ACCOUNT_BUSY, FULL;

		public boolean acquired() {
			return this == ACQUIRED;
		}
	}

	/** Takes a lease for the Question, if the Account runs nothing else and a slot is free. Idempotent for a holder. */
	Mono<Outcome> tryAcquire(String owner, String questionId);

	/** Extends the lease; false when it was lost (it lapsed and a slot went to someone else). */
	Mono<Boolean> renew(String owner, String questionId);

	Mono<Void> release(String owner, String questionId);
}
