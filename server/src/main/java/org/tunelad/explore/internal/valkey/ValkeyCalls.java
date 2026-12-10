package org.tunelad.explore.internal.valkey;

import org.tunelad.explore.AssistantUnavailableException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

/** One place where a store failure, or silence, becomes {@link AssistantUnavailableException}. */
final class ValkeyCalls {

	static final Duration TIMEOUT = Duration.ofSeconds(5);

	private ValkeyCalls() {
	}

	static <T> Mono<T> guard(Mono<T> call) {
		return call.timeout(TIMEOUT).onErrorMap(ValkeyCalls::notYetMapped, ValkeyCalls::unavailable);
	}

	static <T> Flux<T> guard(Flux<T> call) {
		return call.timeout(TIMEOUT).onErrorMap(ValkeyCalls::notYetMapped, ValkeyCalls::unavailable);
	}

	private static boolean notYetMapped(Throwable error) {
		return !(error instanceof AssistantUnavailableException);
	}

	private static AssistantUnavailableException unavailable(Throwable error) {
		return new AssistantUnavailableException("The assistant store is unavailable", error);
	}
}
