package org.tunelad.explore.internal.openai;

import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Reads the {@code data:} payloads of a chat completion stream into the text deltas. */
final class ChatCompletionStream {

	private static final ObjectMapper JSON = new ObjectMapper();

	private ChatCompletionStream() {
	}

	/** Stops at {@code [DONE]}; chunks without text (role, finish reason, usage) give nothing. */
	static Flux<String> deltas(Flux<String> payloads) {
		return payloads.takeWhile(p -> !"[DONE]".equals(p.strip()))
				.concatMapIterable(ChatCompletionStream::delta);
	}

	private static java.util.List<String> delta(String payload) {
		JsonNode content = JSON.readTree(payload).path("choices").path(0).path("delta").path("content");
		return content.isTextual() && !content.asString().isEmpty() ? java.util.List.of(content.asString()) : java.util.List.of();
	}
}
