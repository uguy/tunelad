package org.tunelad.explore.internal;

import org.tunelad.explore.AssistantUnavailableException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Outbound port: the pub/sub channel {@code tunelad.explore.question.<id>}, across instances. */
public interface QuestionChannel {

	String PREFIX = "tunelad.explore.question.";

	/** Best effort: completes once sent; errors are {@link AssistantUnavailableException}. */
	Mono<Void> publish(String questionId, QuestionSignal signal);

	/** Emits when the subscription is in place, so that nothing published after it is missed. */
	Mono<Flux<QuestionSignal>> listen(String questionId);

	/** The model call is dropped (the source cancelled) as soon as a cancel signal arrives, and the flux completes. */
	static Flux<String> dropOnCancel(Flux<String> model, Flux<QuestionSignal> signals) {
		return model.takeUntilOther(signals.filter(QuestionSignal::isCancel));
	}
}
