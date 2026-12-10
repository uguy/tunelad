package org.tunelad.explore.internal.valkey;

import jakarta.annotation.PreDestroy;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.tunelad.explore.internal.QuestionChannel;
import org.tunelad.explore.internal.QuestionSignal;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/** Signals as JSON on {@code tunelad.explore.question.<id>}, in the same best-effort pub/sub style as the live bus. */
public class ValkeyQuestionChannel implements QuestionChannel {

	private final ReactiveStringRedisTemplate template;
	private final ReactiveRedisConnectionFactory connections;
	private final JsonMapper json;
	private ReactiveRedisMessageListenerContainer listeners;

	public ValkeyQuestionChannel(ReactiveStringRedisTemplate template, ReactiveRedisConnectionFactory connections,
			JsonMapper json) {
		this.template = template;
		this.connections = connections;
		this.json = json;
	}

	@Override
	public Mono<Void> publish(String questionId, QuestionSignal signal) {
		return ValkeyCalls.guard(Mono.fromCallable(() -> json.writeValueAsString(signal))
				.flatMap(message -> template.convertAndSend(PREFIX + questionId, message))
				.then());
	}

	@Override
	public Mono<Flux<QuestionSignal>> listen(String questionId) {
		return ValkeyCalls.guard(Mono.fromCallable(this::listeners)
						.flatMap(container -> container.receiveLater(ChannelTopic.of(PREFIX + questionId))))
				.map(messages -> messages
						.map(message -> json.readValue(message.getMessage(), QuestionSignal.class)));
	}

	/** Created on first use: the application starts without Valkey. */
	private synchronized ReactiveRedisMessageListenerContainer listeners() {
		if (listeners == null) {
			listeners = new ReactiveRedisMessageListenerContainer(connections);
		}
		return listeners;
	}

	@PreDestroy
	synchronized void close() {
		if (listeners != null) {
			listeners.destroy();
			listeners = null;
		}
	}
}
