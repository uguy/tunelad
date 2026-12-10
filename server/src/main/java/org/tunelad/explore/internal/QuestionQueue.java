package org.tunelad.explore.internal;

import reactor.core.publisher.Mono;

/**
 * Outbound port: the queue of Questions waiting for the model, in arrival order, shared by every instance. A delivery
 * not acknowledged within the visibility timeout (its worker died) is delivered again, to any consumer.
 */
public interface QuestionQueue {

	/** What a consumer got: {@code redelivered} is true for a Question another worker had taken and did not finish. */
	record Delivery(String entryId, String questionId, boolean redelivered) {
	}

	Mono<Void> enqueue(String questionId);

	/** Takes the next delivery without waiting: first a lapsed one, else the oldest not yet delivered; empty if none. */
	Mono<Delivery> next(String consumer);

	/** Tells the queue the worker is alive, so that the delivery is not given to another one. */
	Mono<Void> keepAlive(String consumer, Delivery delivery);

	/** The delivery is finished, whatever the outcome: it is not delivered again. */
	Mono<Void> acknowledge(Delivery delivery);

	/** The rank among the Questions waiting (1 is next); empty when it is not waiting. */
	Mono<Position> position(String questionId);

	/** 1-based rank among the Questions still waiting. */
	record Position(long rank) {

		public Position {
			if (rank < 1) {
				throw new IllegalArgumentException("a position starts at 1");
			}
		}

		/** What the store answers is a count, 0 for "not waiting". */
		public static boolean isWaiting(long counted) {
			return counted >= 1;
		}
	}
}
