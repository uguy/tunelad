package org.tunelad.explore.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tunelad.explore.AssistantUnavailableException;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Takes Questions from the queue and has the model answer them, on this instance. Each Question holds a lease on the
 * global concurrency slot and its delivery for as long as it runs, both renewed by a heartbeat that also notices a
 * cancel the pub/sub channel missed. Nothing here blocks: the loops are reactive pipelines.
 */
class QuestionWorker {

	private static final Logger log = LoggerFactory.getLogger(QuestionWorker.class);

	private final Questions questions;
	private final QuestionQueue queue;
	private final ConcurrencyGate gate;
	private final QuestionChannel channel;
	private final ModelClient model;
	private final ProgramCaches caches;
	private final Prompt prompt;
	private final int workers;
	private final Duration pollEvery;
	private final Duration heartbeatEvery;
	private final Duration requeueDelay;
	private final String instance = UUID.randomUUID().toString();
	private final List<Disposable> loops = new ArrayList<>();

	QuestionWorker(Questions questions, QuestionQueue queue, ConcurrencyGate gate, QuestionChannel channel,
			ModelClient model, ProgramCaches caches, Prompt prompt, int workers, Duration pollEvery,
			Duration heartbeatEvery, Duration requeueDelay) {
		this.questions = questions;
		this.queue = queue;
		this.gate = gate;
		this.channel = channel;
		this.model = model;
		this.caches = caches;
		this.prompt = prompt;
		this.workers = workers;
		this.pollEvery = pollEvery;
		this.heartbeatEvery = heartbeatEvery;
		this.requeueDelay = requeueDelay;
	}

	synchronized void start() {
		for (var i = 0; i < workers; i++) {
			var consumer = "worker-" + instance + "-" + i;
			loops.add(Flux.interval(pollEvery).onBackpressureDrop()
					.concatMap(tick -> step(consumer).onErrorResume(error -> {
						log.debug("Question worker {} could not go on: {}", consumer, error.toString());
						return Mono.empty();
					})).subscribe());
		}
	}

	synchronized void stop() {
		loops.forEach(Disposable::dispose);
		loops.clear();
	}

	/** Takes one delivery, if there is one, and sees it through. */
	Mono<Void> step(String consumer) {
		return queue.next(consumer).flatMap(delivery -> handle(consumer, delivery));
	}

	private Mono<Void> handle(String consumer, QuestionQueue.Delivery delivery) {
		return questions.find(delivery.questionId())
				.filter(question -> !question.state().isFinal())
				.flatMap(question -> gate.tryAcquire(question.owner(), question.id()).flatMap(outcome ->
						outcome.acquired() ? answerHoldingLease(consumer, delivery, question) : requeue(question)))
				.then(Mono.defer(() -> queue.acknowledge(delivery)));
	}

	/** The Account already runs a Question, or no slot is free: back of the line, after a pause, so no worker spins. */
	private Mono<Void> requeue(Question question) {
		return Mono.delay(requeueDelay).then(queue.enqueue(question.id()));
	}

	private Mono<Void> answerHoldingLease(String consumer, QuestionQueue.Delivery delivery, Question question) {
		return Mono.usingWhen(Mono.just(question), q -> answer(consumer, delivery, q),
				q -> gate.release(q.owner(), q.id()).onErrorResume(error -> Mono.empty()));
	}

	private Mono<Void> answer(String consumer, QuestionQueue.Delivery delivery, Question question) {
		var id = question.id();
		var cancelled = new AtomicBoolean();
		var program = new StringBuilder();
		return channel.listen(id).flatMap(signals -> questions.saveUnlessCancelled(question.with(QuestionState.RUNNING))
				.filter(stored -> stored)
				.flatMap(stored -> {
					var heartbeat = Flux.interval(Duration.ZERO, heartbeatEvery)
							.concatMap(tick -> beat(consumer, delivery, question));
					var stop = Flux.merge(signals, heartbeat).doOnNext(signal -> {
						if (signal.isCancel()) {
							cancelled.set(true);
						}
					});
					return messages(question)
							.flatMap(messages -> QuestionChannel.dropOnCancel(model.stream(messages), stop)
									.concatMap(delta -> {
										program.append(delta);
										return channel.publish(id, QuestionSignal.text(delta))
												.onErrorResume(error -> Mono.empty());
									}).then())
							.then(Mono.defer(() -> cancelled.get() ? Mono.<Void>empty() : finish(question, program.toString())))
							.onErrorResume(error -> cancelled.get() ? Mono.empty() : fail(question, error));
				}));
	}

	private Mono<List<ModelMessage>> messages(Question question) {
		if (!question.isRepair()) {
			return Mono.just(ModelMessages.question(prompt.text(), question.text()));
		}
		return questions.find(question.repairOf()).filter(repaired -> repaired.program() != null)
				.switchIfEmpty(Mono.error(() -> new IllegalStateException("The Question to repair is gone")))
				.map(repaired -> ModelMessages.repair(prompt.text(), question.text(), repaired.program(),
						question.errors() == null ? List.of() : question.errors()));
	}

	/** Keeps the lease and the delivery alive; emits a cancel when the stored Question says so, in case the signal was lost. */
	private Flux<QuestionSignal> beat(String consumer, QuestionQueue.Delivery delivery, Question question) {
		return gate.renew(question.owner(), question.id())
				.doOnNext(renewed -> {
					if (!renewed) {
						log.warn("Question {} lost its lease while running", question.id());
					}
				})
				.onErrorResume(error -> Mono.empty())
				.then(queue.keepAlive(consumer, delivery).onErrorResume(error -> Mono.empty()))
				.then(questions.find(question.id()).onErrorResume(error -> Mono.empty()))
				.filter(stored -> stored.state() == QuestionState.CANCELLED)
				.map(stored -> QuestionSignal.cancel()).flux();
	}

	private Mono<Void> finish(Question question, String program) {
		if (program.isBlank()) {
			return fail(question, new IllegalStateException("The model gave no answer"));
		}
		var answered = question.answered(program);
		return questions.saveUnlessCancelled(answered).flatMap(stored -> {
			if (!stored) {
				return Mono.<Void>empty();
			}
			return caches.remember(answered).onErrorResume(error -> Mono.empty())
					.then(channel.publish(question.id(), QuestionSignal.answered(program))
							.onErrorResume(error -> Mono.empty()));
		});
	}

	private Mono<Void> fail(Question question, Throwable error) {
		if (error instanceof AssistantUnavailableException unavailable) {
			return Mono.error(unavailable);
		}
		log.warn("Question {} failed: {}", question.id(), error.toString());
		return questions.saveUnlessCancelled(question.with(QuestionState.FAILED)).flatMap(stored -> stored
				? channel.publish(question.id(), QuestionSignal.failed(QuestionService.FAILURE))
						.onErrorResume(e -> Mono.empty())
				: Mono.<Void>empty());
	}
}
