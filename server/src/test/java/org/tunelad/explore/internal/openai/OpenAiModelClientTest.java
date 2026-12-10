package org.tunelad.explore.internal.openai;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import org.tunelad.explore.internal.ModelMessage;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class OpenAiModelClientTest {

	private HttpServer server;

	@AfterEach
	void stop() {
		if (server != null) {
			server.stop(0);
		}
	}

	@Test
	void deltasAreAccumulatedUntilDone() {
		var payloads = Flux.just(
				"{\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}",
				"{\"choices\":[{\"delta\":{\"content\":\"root = \"}}]}",
				"{\"choices\":[{\"delta\":{\"content\":\"Stack([])\"}}]}",
				"{\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}",
				"[DONE]",
				"{\"choices\":[{\"delta\":{\"content\":\"ignored\"}}]}");

		StepVerifier.create(ChatCompletionStream.deltas(payloads).collectList())
				.assertNext(deltas -> assertThat(String.join("", deltas)).isEqualTo("root = Stack([])"))
				.verifyComplete();
	}

	@Test
	void theRequestStreamsWithoutThinkingAndCarriesOnlyTheMessages() throws Exception {
		var received = new AtomicReference<String>();
		var client = serving(200, "data: {\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}\n\ndata: [DONE]\n\n", received);

		StepVerifier.create(client.stream(List.of(ModelMessage.system("S"), ModelMessage.user("Q"))))
				.expectNext("hi").verifyComplete();

		var body = new ObjectMapper().readTree(received.get());
		assertThat(body.path("stream").asBoolean()).isTrue();
		assertThat(body.path("chat_template_kwargs").path("enable_thinking").asBoolean(true)).isFalse();
		assertThat(body.path("max_tokens").asInt()).isEqualTo(50);
		assertThat(body.path("messages")).hasSize(2);
		assertThat(body.has("model")).isFalse();
	}

	@Test
	void anErrorStatusFailsTheStream() {
		var client = serving(500, "boom", new AtomicReference<>());

		StepVerifier.create(client.stream(List.of(ModelMessage.user("Q")))).expectError().verify(Duration.ofSeconds(5));
	}

	@Test
	void anUnreachableEndpointFailsTheStream() {
		var client = new OpenAiModelClient(WebClient.builder(), "http://127.0.0.1:1/v1", "", 50, 0.2, Duration.ofSeconds(2));

		StepVerifier.create(client.stream(List.of(ModelMessage.user("Q")))).expectError().verify(Duration.ofSeconds(5));
	}

	private OpenAiModelClient serving(int status, String body, AtomicReference<String> received) {
		try {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/v1/chat/completions", exchange -> {
				received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
				var bytes = body.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(status, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
			});
			server.start();
			return new OpenAiModelClient(WebClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
					"", 50, 0.2, Duration.ofSeconds(5));
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
