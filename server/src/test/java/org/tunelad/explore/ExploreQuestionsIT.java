package org.tunelad.explore;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import org.tunelad.explore.internal.ModelMessage;
import org.tunelad.explore.internal.Questions;
import org.tunelad.explore.internal.ScriptedModelClient;
import reactor.core.publisher.Flux;
import tools.jackson.databind.JsonNode;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests for openspec/changes/add-explore-generative-ui/specs/explore/assistant, over a scripted model and the shared
 * Valkey. The assistant is on here and off in every other test. The context is closed afterwards so that its worker
 * stops taking Questions from the shared queue.
 */
@Import(ExploreQuestionsIT.Config.class)
@TestPropertySource(properties = { "tunelad.explore.assistant.enabled=true",
		"tunelad.explore.assistant.rate-limit.capacity=3", "tunelad.explore.assistant.rate-limit.refill-tokens=3" })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExploreQuestionsIT extends AbstractApiTest {

	private static final String PROGRAM = "root = Text(\"hello\")";
	private static final AtomicBoolean STORE_DOWN = new AtomicBoolean();

	/** The model is scripted, and the Question store can be made to fail like an unreachable Valkey. */
	@TestConfiguration(proxyBeanMethods = false)
	static class Config {

		@Bean
		@Primary
		ScriptedModelClient scriptedModel() {
			return new ScriptedModelClient();
		}

		@Bean
		static BeanPostProcessor unreachableStore() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessAfterInitialization(Object bean, String name) {
					if (!(bean instanceof Questions questions)) {
						return bean;
					}
					return Proxy.newProxyInstance(Questions.class.getClassLoader(), new Class<?>[] { Questions.class },
							(proxy, method, args) -> {
								if (STORE_DOWN.get()) {
									return reactor.core.publisher.Mono.error(
											new AssistantUnavailableException("down", new RuntimeException()));
								}
								try {
									return method.invoke(questions, args);
								} catch (java.lang.reflect.InvocationTargetException e) {
									throw e.getCause();
								}
							});
				}
			};
		}
	}

	@Autowired
	ScriptedModelClient model;

	@BeforeEach
	void scriptedModelStartsAgain() {
		STORE_DOWN.set(false);
		model.reset();
	}

	private static String user() {
		return TestTokens.bearer("asker-" + UUID.randomUUID(), "Asker");
	}

	private WebTestClient.ResponseSpec post(String token, Map<String, Object> body) {
		return client.post().uri("/api/explore/questions").headers(h -> h.setBearerAuth(token))
				.contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange();
	}

	private JsonNode ask(String token, String text) {
		return post(token, Map.of("text", text)).expectStatus().isCreated().expectBody(JsonNode.class).returnResult()
				.getResponseBody();
	}

	private JsonNode get(String token, String id) {
		return client.get().uri("/api/explore/questions/{id}", id).headers(h -> h.setBearerAuth(token)).exchange()
				.expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
	}

	private JsonNode awaitState(String token, String id, String state) {
		return await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100))
				.until(() -> get(token, id), question -> question.get("state").asString().equals(state));
	}

	private List<ServerSentEvent<Map<String, Object>>> events(String token, String id) {
		return client.get().uri("/api/explore/questions/{id}/events", id).headers(h -> h.setBearerAuth(token))
				.accept(MediaType.TEXT_EVENT_STREAM).exchange().expectStatus().isOk()
				.returnResult(new ParameterizedTypeReference<ServerSentEvent<Map<String, Object>>>() {
				}).getResponseBody().filter(e -> e.event() != null).collectList().block(Duration.ofSeconds(30));
	}

	@Test
	void a_question_is_created_with_a_location_and_is_answered() {
		var token = user();
		model.answering("root = ", "Text(\"hello\")");
		var text = "Which Dance type has the most Tunes? " + UUID.randomUUID();

		var created = post(token, Map.of("text", "  " + text + "  ")).expectStatus().isCreated()
				.expectHeader().valueMatches("Location", "/api/explore/questions/[0-9a-f-]{36}").expectBody(JsonNode.class)
				.returnResult().getResponseBody();

		assertThat(created.get("state").asString()).isIn("queued", "answering");
		assertThat(created.get("text").asString()).isEqualTo(text);
		var answered = awaitState(token, created.get("id").asString(), "answered");
		assertThat(answered.get("program").asString()).isEqualTo(PROGRAM);
		assertThat(model.calls()).hasSize(1);
		assertThat(model.calls().get(0)).extracting(ModelMessage::role).containsExactly("system", "user");
		assertThat(model.calls().get(0).get(1).content()).isEqualTo(text);
	}

	@Test
	void a_blank_or_oversized_text_is_refused_and_nothing_is_queued() {
		var token = user();

		post(token, Map.of("text", "   ")).expectStatus().isBadRequest();
		post(token, Map.of("text", "a".repeat(501))).expectStatus().isBadRequest();

		assertThat(model.calls()).isEmpty();
	}

	@Test
	void another_accounts_question_is_not_found() {
		var owner = user();
		model.answering(PROGRAM);
		var id = ask(owner, "Top tunes?").get("id").asString();

		client.get().uri("/api/explore/questions/{id}", id).headers(h -> h.setBearerAuth(user())).exchange()
				.expectStatus().isNotFound();
		client.delete().uri("/api/explore/questions/{id}", id).headers(h -> h.setBearerAuth(user())).exchange()
				.expectStatus().isNotFound();
		client.get().uri("/api/explore/questions/{id}/events", id).headers(h -> h.setBearerAuth(user())).exchange()
				.expectStatus().isNotFound();
		client.get().uri("/api/explore/questions/{id}", "unknown").headers(h -> h.setBearerAuth(owner)).exchange()
				.expectStatus().isNotFound();
		post(user(), Map.of("text", "Top tunes?", "repairOf", id, "errors", List.of("e"))).expectStatus().isNotFound();
		client.post().uri("/api/explore/questions").contentType(MediaType.APPLICATION_JSON)
				.bodyValue(Map.of("text", "x")).exchange().expectStatus().isUnauthorized();
	}

	@Test
	void progress_then_text_deltas_then_the_whole_program() {
		var token = user();
		model.scripted(messages -> Flux.just("root = ", "Text(\"hello\")").delayElements(Duration.ofMillis(300))
				.delaySubscription(Duration.ofSeconds(1)));
		var id = ask(token, "Top reels?").get("id").asString();

		var events = events(token, id);

		assertThat(events).extracting(ServerSentEvent::event).startsWith("progress").endsWith("answered").contains("text");
		var text = events.stream().filter(e -> e.event().equals("text")).map(e -> (String) e.data().get("text")).toList();
		assertThat(String.join("", text)).isEqualTo(PROGRAM);
		assertThat(events.get(events.size() - 1).data().get("text")).isEqualTo(PROGRAM);
	}

	@Test
	void a_repeated_question_is_answered_from_the_cache_without_the_model() {
		var first = user();
		model.scripted(messages -> Flux.just(PROGRAM).delaySubscription(Duration.ofMillis(500)));
		var text = "Which dance type has the most tunes? " + UUID.randomUUID();
		var id = ask(first, text).get("id").asString();
		assertThat(events(first, id)).extracting(ServerSentEvent::event).endsWith("answered");
		assertThat(model.calls()).hasSize(1);

		var again = post(user(), Map.of("text", " " + text.toUpperCase().replace(" ", "  ") + " ")).expectStatus().isCreated()
				.expectBody(JsonNode.class).returnResult().getResponseBody();

		assertThat(again.get("state").asString()).isEqualTo("answered");
		assertThat(again.get("program").asString()).isEqualTo(PROGRAM);
		assertThat(model.calls()).hasSize(1);
	}

	@Test
	void one_repair_is_allowed_and_evicts_the_cached_program() {
		var token = user();
		var jigs = "Top jigs? " + UUID.randomUUID();
		model.answering(PROGRAM);
		var id = ask(token, jigs).get("id").asString();
		awaitState(token, id, "answered");
		model.answering("root = Text(\"fixed\")");

		var repair = post(token, Map.of("text", jigs, "repairOf", id, "errors", List.of("unresolved: rows")))
				.expectStatus().isCreated().expectBody(JsonNode.class).returnResult().getResponseBody();

		var repaired = awaitState(token, repair.get("id").asString(), "answered");
		assertThat(repaired.get("program").asString()).isEqualTo("root = Text(\"fixed\")");
		assertThat(model.calls()).hasSize(2);
		var messages = model.calls().get(1);
		assertThat(messages).extracting(ModelMessage::role).containsExactly("system", "user", "assistant", "user");
		assertThat(messages.get(2).content()).isEqualTo(PROGRAM);
		assertThat(messages.get(3).content()).contains("unresolved: rows");
		post(token, Map.of("text", jigs, "repairOf", id, "errors", List.of("again"))).expectStatus().isBadRequest();
		// A repair's own program is not cached, and the faulty one is gone: the next Account asks the model again
		var other = user();
		ask(other, jigs);
		await().atMost(Duration.ofSeconds(30)).until(() -> model.calls().size() == 3);
	}

	@Test
	void oversized_errors_are_refused() {
		var token = user();
		model.answering(PROGRAM);
		var id = ask(token, "Top slides?").get("id").asString();
		awaitState(token, id, "answered");

		post(token, Map.of("text", "Top slides?", "repairOf", id, "errors", Collections.nCopies(21, "e")))
				.expectStatus().isBadRequest();
		post(token, Map.of("text", "Top slides?", "repairOf", id, "errors", List.of("e".repeat(301))))
				.expectStatus().isBadRequest();
		post(token, Map.of("text", "Top slides?", "errors", List.of("e"))).expectStatus().isBadRequest();
	}

	@Test
	void an_account_over_its_limit_waits() {
		var token = user();
		model.scripted(messages -> Flux.never());
		var ids = IntStream.range(0, 3).mapToObj(i -> ask(token, "Question " + i).get("id").asString()).toList();
		await().atMost(Duration.ofSeconds(10)).until(() -> model.calls().size() == 1);

		post(token, Map.of("text", "One too many")).expectStatus().isEqualTo(429).expectHeader()
				.value("Retry-After", value -> assertThat(Long.parseLong(value)).isPositive());

		ids.forEach(id -> client.delete().uri("/api/explore/questions/{id}", id).headers(h -> h.setBearerAuth(token))
				.exchange().expectStatus().isOk());
		await().atMost(Duration.ofSeconds(10)).until(() -> model.cancelled() == 1);
	}

	@Test
	void a_cancelled_question_drops_the_model_call_and_ends_its_stream() {
		var token = user();
		model.scripted(messages -> Flux.just("root = ").concatWith(Flux.never()));
		var id = ask(token, "Slow one").get("id").asString();
		awaitState(token, id, "answering");

		var stream = client.get().uri("/api/explore/questions/{id}/events", id).headers(h -> h.setBearerAuth(token))
				.accept(MediaType.TEXT_EVENT_STREAM).exchange().returnResult(
						new ParameterizedTypeReference<ServerSentEvent<Map<String, Object>>>() {
						}).getResponseBody().filter(e -> e.event() != null).collectList().toFuture();
		var cancelled = client.delete().uri("/api/explore/questions/{id}", id).headers(h -> h.setBearerAuth(token))
				.exchange().expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();

		assertThat(cancelled.get("state").asString()).isEqualTo("cancelled");
		await().atMost(Duration.ofSeconds(10)).until(() -> model.cancelled() == 1);
		await().atMost(Duration.ofSeconds(10)).until(stream::isDone);
		assertThat(stream.join()).extracting(ServerSentEvent::event).endsWith("cancelled");
		assertThat(get(token, id).has("program")).isFalse();
		assertThat(get(token, id).get("state").asString()).isEqualTo("cancelled");
	}

	@Test
	void a_model_that_cannot_be_reached_fails_the_question_and_dashboards_still_load() {
		var token = user();
		model.failing(new IllegalStateException("connection refused"));
		var id = ask(token, "Anything?").get("id").asString();

		var failed = awaitState(token, id, "failed");

		assertThat(failed.get("message").asString()).isNotBlank();
		assertThat(failed.has("program")).isFalse();
		client.get().uri("/api/explore/dashboards").headers(h -> h.setBearerAuth(token)).exchange().expectStatus().isOk();
	}

	@Test
	void an_unreachable_store_answers_503_while_dashboards_and_queries_still_work() {
		var token = user();
		STORE_DOWN.set(true);

		post(token, Map.of("text", "Top tunes?")).expectStatus().isEqualTo(503);
		client.get().uri("/api/explore/questions/{id}", "any").headers(h -> h.setBearerAuth(token)).exchange()
				.expectStatus().isEqualTo(503);

		client.get().uri("/api/explore/dashboards").headers(h -> h.setBearerAuth(token)).exchange().expectStatus().isOk();
		client.get().uri("/api/explore/queries/dance_types").headers(h -> h.setBearerAuth(token)).exchange()
				.expectStatus().isOk();
	}
}
