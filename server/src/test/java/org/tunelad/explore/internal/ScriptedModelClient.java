package org.tunelad.explore.internal;

import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** A model that answers from a script and records the messages it was sent and whether a call was cancelled. */
public final class ScriptedModelClient implements ModelClient {

	private final List<List<ModelMessage>> calls = new CopyOnWriteArrayList<>();

	private volatile Function<List<ModelMessage>, Flux<String>> script = m -> Flux.empty();

	private volatile int cancelled;

	public ScriptedModelClient answering(String... deltas) {
		script = m -> Flux.just(deltas);
		return this;
	}

	public ScriptedModelClient failing(RuntimeException error) {
		script = m -> Flux.error(error);
		return this;
	}

	public ScriptedModelClient scripted(Function<List<ModelMessage>, Flux<String>> script) {
		this.script = script;
		return this;
	}

	@Override
	public Flux<String> stream(List<ModelMessage> messages) {
		calls.add(messages);
		return script.apply(messages).doOnCancel(() -> cancelled++);
	}

	/** Forgets what was recorded and goes back to an empty answer, between tests that share one application. */
	public ScriptedModelClient reset() {
		calls.clear();
		cancelled = 0;
		script = m -> Flux.empty();
		return this;
	}

	public List<List<ModelMessage>> calls() {
		return new ArrayList<>(calls);
	}

	public int cancelled() {
		return cancelled;
	}
}
