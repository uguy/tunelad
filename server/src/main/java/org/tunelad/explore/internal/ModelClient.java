package org.tunelad.explore.internal;

import reactor.core.publisher.Flux;

import java.util.List;

/**
 * Outbound port to the language model: one streamed chat completion, no tools. Cancelling the subscription cancels the
 * call, which is how a cancelled Question frees the model.
 */
public interface ModelClient {

	/** The text deltas of the answer, in order; fails when the model cannot be reached or answers an error. */
	Flux<String> stream(List<ModelMessage> messages);
}
