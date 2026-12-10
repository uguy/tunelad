package org.tunelad.explore.internal.openai;

import org.tunelad.explore.internal.ModelClient;
import org.tunelad.explore.internal.ModelMessage;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A streamed chat completion against an OpenAI-compatible endpoint (llama.cpp's server by default). Thinking is off
 * because it made answers several times slower with no better result. The subscription's cancellation closes the call.
 */
public final class OpenAiModelClient implements ModelClient {

	private static final ObjectMapper JSON = new ObjectMapper();

	private final WebClient client;

	private final String model;

	private final int maxTokens;

	private final double temperature;

	private final Duration timeout;

	public OpenAiModelClient(WebClient.Builder builder, String endpoint, String model, int maxTokens,
			double temperature, Duration timeout) {
		this.client = builder.baseUrl(endpoint).build();
		this.model = model;
		this.maxTokens = maxTokens;
		this.temperature = temperature;
		this.timeout = timeout;
	}

	@Override
	public Flux<String> stream(List<ModelMessage> messages) {
		return client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
				.accept(MediaType.TEXT_EVENT_STREAM).bodyValue(body(messages)).retrieve()
				.bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {
				})
				.mapNotNull(ServerSentEvent::data)
				.transform(ChatCompletionStream::deltas)
				.timeout(timeout);
	}

	String body(List<ModelMessage> messages) {
		var body = new LinkedHashMap<String, Object>();
		if (!model.isBlank()) {
			body.put("model", model);
		}
		body.put("messages", messages.stream().map(m -> Map.of("role", m.role(), "content", m.content())).toList());
		body.put("stream", true);
		body.put("max_tokens", maxTokens);
		body.put("temperature", temperature);
		body.put("chat_template_kwargs", Map.of("enable_thinking", false));
		return JSON.writeValueAsString(body);
	}
}
