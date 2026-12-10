package org.tunelad.explore.internal.valkey;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.tunelad.RedisContainerDefinition;
import org.tunelad.explore.internal.ConcurrencyGate.Outcome;
import org.tunelad.explore.internal.Question;
import org.tunelad.explore.internal.QuestionChannel;
import org.tunelad.explore.internal.QuestionQueue;
import org.tunelad.explore.internal.QuestionSignal;
import org.tunelad.explore.internal.QuestionState;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The Valkey adapters of the assistant against the shared container, without the Spring application. */
class AssistantValkeyIT {

	private static final Duration SHORT = Duration.ofMillis(300);

	private static GenericContainer<?> valkey;
	private static LettuceConnectionFactory connections;
	private static ReactiveStringRedisTemplate template;
	private static final JsonMapper JSON = JsonMapper.builder().build();

	@BeforeAll
	static void connect() {
		valkey = new RedisContainerDefinition().valkeyContainer();
		valkey.start();
		connections = new LettuceConnectionFactory(valkey.getHost(), valkey.getMappedPort(RedisContainerDefinition.PORT));
		connections.afterPropertiesSet();
		template = new ReactiveStringRedisTemplate(connections);
	}

	@AfterAll
	static void disconnect() {
		connections.destroy();
	}

	private static String id() {
		return UUID.randomUUID().toString();
	}

	private ValkeyQuestionQueue freshQueue(Duration visibility) {
		template.delete(ValkeyQuestionQueue.STREAM).block();
		return new ValkeyQuestionQueue(template, visibility);
	}

	@Test
	void a_question_is_stored_as_json_and_read_back() {
		var questions = new ValkeyQuestions(template, JSON, Duration.ofMinutes(1));
		var question = Question.queued(id(), "a1", "Top Tunes?", Instant.parse("2026-01-01T00:00:00Z"), null);

		StepVerifier.create(questions.save(question).then(questions.find(question.id()))).expectNext(question)
				.verifyComplete();
		var raw = template.opsForValue().get(ValkeyQuestions.KEY_PREFIX + question.id()).block();
		assertThat(raw).startsWith("{").contains("\"state\":\"QUEUED\"");
		StepVerifier.create(questions.find(id())).verifyComplete();
	}

	@Test
	void a_cancelled_question_is_not_overwritten_by_a_late_worker() {
		var questions = new ValkeyQuestions(template, JSON, Duration.ofMinutes(1));
		var question = Question.queued(id(), "a1", "?", Instant.now(), null);

		StepVerifier.create(questions.save(question)
				.then(questions.saveUnlessCancelled(question.with(QuestionState.RUNNING)))).expectNext(true).verifyComplete();
		StepVerifier.create(questions.save(question.with(QuestionState.CANCELLED))
				.then(questions.saveUnlessCancelled(question.answered("root = Stack([])")))).expectNext(false).verifyComplete();
		StepVerifier.create(questions.find(question.id())).expectNextMatches(q -> q.state() == QuestionState.CANCELLED
				&& q.program() == null).verifyComplete();
	}

	@Test
	void two_consumers_take_the_questions_in_arrival_order_each_once() {
		var queue = freshQueue(Duration.ofMinutes(1));
		var ids = List.of(id(), id(), id());
		Flux.fromIterable(ids).concatMap(queue::enqueue).blockLast();

		var first = queue.next("worker-a").block();
		var second = queue.next("worker-b").block();
		var third = queue.next("worker-a").block();

		assertThat(List.of(first.questionId(), second.questionId(), third.questionId())).containsExactlyElementsOf(ids);
		assertThat(first.redelivered()).isFalse();
		StepVerifier.create(queue.next("worker-b")).verifyComplete();
	}

	@Test
	void the_position_is_the_rank_among_the_questions_still_waiting() {
		var queue = freshQueue(Duration.ofMinutes(1));
		var ids = List.of(id(), id(), id());
		Flux.fromIterable(ids).concatMap(queue::enqueue).blockLast();

		assertThat(queue.position(ids.get(0)).block().rank()).isEqualTo(1);
		assertThat(queue.position(ids.get(2)).block().rank()).isEqualTo(3);
		queue.next("worker-a").block();
		assertThat(queue.position(ids.get(2)).block().rank()).isEqualTo(2);
		StepVerifier.create(queue.position(ids.get(0))).verifyComplete();
		StepVerifier.create(queue.position(id())).verifyComplete();
	}

	@Test
	void a_delivery_whose_worker_died_is_delivered_again_to_another() {
		var queue = freshQueue(SHORT);
		var question = id();
		queue.enqueue(question).block();
		var lost = queue.next("dead-worker").block();
		StepVerifier.create(queue.next("live-worker")).verifyComplete();

		await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
			var again = queue.next("live-worker").block();
			assertThat(again).isNotNull();
			assertThat(again.questionId()).isEqualTo(question);
			assertThat(again.redelivered()).isTrue();
			assertThat(again.entryId()).isEqualTo(lost.entryId());
		});
	}

	@Test
	void a_worker_that_keeps_alive_or_acknowledges_is_not_taken_over() {
		var queue = freshQueue(Duration.ofMillis(800));
		queue.enqueue(id()).block();
		queue.enqueue(id()).block();
		var working = queue.next("worker-a").block();
		var finished = queue.next("worker-a").block();
		queue.acknowledge(finished).block();

		for (int i = 0; i < 4; i++) {
			queue.keepAlive("worker-a", working).block();
			StepVerifier.create(queue.next("worker-b")).verifyComplete();
			sleep(300);
		}
	}

	@Test
	void the_global_concurrency_is_one_across_instances_and_an_account_runs_one_question() {
		template.delete(ValkeyConcurrencyGate.LEASES).block();
		var one = new ValkeyConcurrencyGate(template, 1, Duration.ofMinutes(1));
		var other = new ValkeyConcurrencyGate(template, 1, Duration.ofMinutes(1));
		var ann = "ann-" + id();
		var bob = "bob-" + id();
		var first = id();
		var second = id();

		assertThat(one.tryAcquire(ann, first).block()).isEqualTo(Outcome.ACQUIRED);
		assertThat(other.tryAcquire(bob, second).block()).isEqualTo(Outcome.FULL);
		assertThat(other.tryAcquire(ann, second).block()).isEqualTo(Outcome.ACCOUNT_BUSY);
		assertThat(one.tryAcquire(ann, first).block()).isEqualTo(Outcome.ACQUIRED);
		assertThat(one.renew(ann, first).block()).isTrue();

		one.release(ann, first).block();
		assertThat(other.tryAcquire(bob, second).block()).isEqualTo(Outcome.ACQUIRED);
		one.release(bob, second).block();
	}

	@Test
	void a_lease_whose_holder_died_expires_and_frees_the_slot() {
		template.delete(ValkeyConcurrencyGate.LEASES).block();
		var gate = new ValkeyConcurrencyGate(template, 1, SHORT);
		var ann = "ann-" + id();
		var bob = "bob-" + id();

		assertThat(gate.tryAcquire(ann, id()).block()).isEqualTo(Outcome.ACQUIRED);
		assertThat(gate.tryAcquire(bob, id()).block()).isEqualTo(Outcome.FULL);

		await().atMost(Duration.ofSeconds(5)).untilAsserted(
				() -> assertThat(gate.tryAcquire(bob, id()).block()).isEqualTo(Outcome.ACQUIRED));
		assertThat(gate.renew(ann, id()).block()).isFalse();
	}

	@Test
	void a_cancel_signal_is_observed_and_drops_the_model_call() {
		var channel = new ValkeyQuestionChannel(template, connections, JSON);
		var question = id();
		var received = new CopyOnWriteArrayList<QuestionSignal>();
		var modelCancelled = new AtomicBoolean();
		var model = Sinks.many().unicast().<String>onBackpressureBuffer();
		var signals = channel.listen(question).block();
		var run = QuestionChannel.dropOnCancel(
				model.asFlux().doOnCancel(() -> modelCancelled.set(true)),
				signals.doOnNext(received::add)).subscribe();

		channel.publish(question, QuestionSignal.text("Stack(")).block();
		channel.publish(question, QuestionSignal.cancel()).block();

		await().atMost(Duration.ofSeconds(5)).until(modelCancelled::get);
		assertThat(received).extracting(QuestionSignal::kind)
				.contains(QuestionSignal.Kind.TEXT, QuestionSignal.Kind.CANCEL);
		assertThat(run.isDisposed()).isTrue();
		channel.close();
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
