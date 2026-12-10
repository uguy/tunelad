package org.tunelad.explore.internal;

import org.tunelad.account.AccountRef;
import org.tunelad.explore.AskQuestion;
import org.tunelad.explore.AskQuestionCommand;
import org.tunelad.explore.CancelQuestion;
import org.tunelad.explore.FollowQuestion;
import org.tunelad.explore.QuestionDTO;
import org.tunelad.explore.QuestionEvent;
import org.tunelad.explore.ReadQuestion;
import org.tunelad.infrastructure.NotFoundException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/**
 * Questions to the assistant: accepting them, reading, cancelling and following. The model is called by
 * {@link QuestionWorker}, on whichever instance takes the Question from the queue.
 */
class QuestionService implements AskQuestion, ReadQuestion, CancelQuestion, FollowQuestion {

	static final String FAILURE = "The assistant could not answer. Ask again.";

	private final Questions questions;
	private final QuestionQueue queue;
	private final QuestionChannel channel;
	private final QuestionLimiter limiter;
	private final ProgramCaches caches;
	private final Clock clock;
	private final Duration recheckEvery;

	QuestionService(Questions questions, QuestionQueue queue, QuestionChannel channel, QuestionLimiter limiter,
			ProgramCaches caches, Clock clock, Duration recheckEvery) {
		this.questions = questions;
		this.queue = queue;
		this.channel = channel;
		this.limiter = limiter;
		this.caches = caches;
		this.clock = clock;
		this.recheckEvery = recheckEvery;
	}

	@Override
	public Mono<QuestionDTO> ask(AccountRef account, AskQuestionCommand command) {
		return Mono.defer(() -> {
			var asked = QuestionRules.validate(command);
			return (asked.isRepair() ? repair(account, asked) : first(account, asked)).flatMap(this::dto);
		});
	}

	private Mono<Question> first(AccountRef account, QuestionRules.Asked asked) {
		return limiter.check(account).then(Mono.defer(() -> {
			var question = Question.queued(newId(), account.id(), asked.text(), clock.instant(), null);
			return caches.find(asked.text())
					.flatMap(program -> questions.save(question.answered(program)).thenReturn(question.answered(program)))
					.switchIfEmpty(Mono.defer(() -> queued(question)));
		}));
	}

	private Mono<Question> repair(AccountRef account, QuestionRules.Asked asked) {
		return questions.find(asked.repairOf()).switchIfEmpty(Mono.error(NotFoundException::new))
				.doOnNext(repaired -> QuestionRules.checkRepairable(repaired, account.id()))
				.flatMap(repaired -> limiter.check(account).then(Mono.defer(() -> {
					var question = Question.repair(newId(), account.id(), asked.text(), clock.instant(), repaired.id(),
							asked.errors());
					return queued(question).flatMap(saved -> questions.save(repaired.markRepaired())
							.then(caches.forget(repaired).onErrorResume(e -> Mono.empty())).thenReturn(saved));
				})));
	}

	private Mono<Question> queued(Question question) {
		return questions.save(question).then(queue.enqueue(question.id())).thenReturn(question);
	}

	@Override
	public Mono<QuestionDTO> read(AccountRef account, String id) {
		return owned(account, id).flatMap(this::dto);
	}

	@Override
	public Mono<QuestionDTO> cancel(AccountRef account, String id) {
		return owned(account, id).flatMap(question -> {
			if (question.state().isFinal()) {
				return Mono.just(question);
			}
			var cancelled = question.with(QuestionState.CANCELLED);
			return questions.save(cancelled)
					.then(channel.publish(id, QuestionSignal.cancel()).onErrorResume(e -> Mono.empty()))
					.thenReturn(cancelled);
		}).flatMap(this::dto);
	}

	@Override
	public Flux<QuestionEvent> follow(AccountRef account, String id) {
		return owned(account, id).flatMapMany(question -> {
			if (question.state().isFinal()) {
				return Flux.just(finalEvent(question));
			}
			// Subscribed before the stored state is read, so that nothing falls in between; the periodic re-read
			// covers a signal that pub/sub dropped, such as the last one.
			return channel.listen(id).flatMapMany(signals -> Flux.merge(signals.map(QuestionService::event),
							snapshot(id, true).concatWith(Flux.interval(recheckEvery).concatMap(tick -> snapshot(id, false)))))
					.takeUntil(QuestionEvent::isFinal);
		});
	}

	private Flux<QuestionEvent> snapshot(String id, boolean always) {
		return questions.find(id).flatMapMany(question -> {
			if (question.state().isFinal()) {
				return Flux.just(finalEvent(question));
			}
			if (question.state() == QuestionState.QUEUED) {
				return queue.position(id).map(position -> QuestionEvent.progress(position.rank()))
						.switchIfEmpty(Mono.just(QuestionEvent.progress(0))).flux();
			}
			return always ? Flux.just(QuestionEvent.progress(0)) : Flux.<QuestionEvent>empty();
		}).switchIfEmpty(Flux.just(QuestionEvent.failed("The Question is gone. Ask again.")));
	}

	private static QuestionEvent event(QuestionSignal signal) {
		return switch (signal.kind()) {
			case PROGRESS -> QuestionEvent.progress(Long.parseLong(signal.value()));
			case TEXT -> QuestionEvent.text(signal.value());
			case ANSWERED -> QuestionEvent.answered(signal.value());
			case FAILED -> QuestionEvent.failed(signal.value());
			case CANCEL -> QuestionEvent.cancelled();
		};
	}

	private static QuestionEvent finalEvent(Question question) {
		return switch (question.state()) {
			case ANSWERED -> QuestionEvent.answered(question.program());
			case CANCELLED -> QuestionEvent.cancelled();
			default -> QuestionEvent.failed(FAILURE);
		};
	}

	private Mono<Question> owned(AccountRef account, String id) {
		return questions.find(id).filter(question -> question.owner().equals(account.id()));
	}

	private Mono<QuestionDTO> dto(Question question) {
		var position = question.state() == QuestionState.QUEUED
				? queue.position(question.id()).map(p -> p.rank()).onErrorResume(e -> Mono.empty())
				: Mono.<Long>empty();
		return position.map(rank -> dto(question, rank)).defaultIfEmpty(dto(question, null));
	}

	static QuestionDTO dto(Question question, Long position) {
		var state = switch (question.state()) {
			case QUEUED -> "queued";
			case RUNNING -> "answering";
			case ANSWERED -> "answered";
			case FAILED -> "failed";
			case CANCELLED -> "cancelled";
		};
		return new QuestionDTO(question.id(), question.text(), state,
				question.state() == QuestionState.ANSWERED ? question.program() : null, position,
				question.state() == QuestionState.FAILED ? FAILURE : null);
	}

	private static String newId() {
		return UUID.randomUUID().toString();
	}
}
