package org.tunelad.enrichment.internal;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.core.publisher.MonoSink;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * The politeness gate of MusicBrainz, shared by the whole application: its requests run one at a time, in the order they
 * were asked for, and a second passes between the end of one and the start of the next, whoever asked (a background
 * lookup, a request of an Account, another replica's thread). Waiting for a turn never blocks a thread, and a caller that
 * gives up leaves the queue without taking a turn.
 */
@Component
class MusicBrainzGate {

    /** How long a turn may last: a request that never finishes must not close the gate for everyone else. */
    private static final Duration LONGEST_TURN = Duration.ofMinutes(1);

    /** One caller waiting for its turn. */
    private static final class Turn {
        final MonoSink<Runnable> grant;
        final AtomicBoolean abandoned = new AtomicBoolean();

        Turn(MonoSink<Runnable> grant) {
            this.grant = grant;
        }
    }

    private final Sinks.Many<Turn> queue = Sinks.many().unicast().onBackpressureBuffer();

    private final Disposable worker;

    MusicBrainzGate() {
        this(Duration.ofSeconds(1));
    }

    MusicBrainzGate(Duration spacing) {
        this.worker = queue.asFlux()
                .concatMap(turn -> turn.abandoned.get() ? Mono.<Void>empty()
                        : Mono.<Void>create(done -> turn.grant.success((Runnable) done::success))
                                .timeout(LONGEST_TURN)
                                .onErrorResume(error -> Mono.empty())
                                .then(Mono.delay(spacing)).then())
                .subscribe();
    }

    /**
     * Runs the request in its turn: it is subscribed to only when no other request is running and a second has passed
     * since the last one ended; its result, error or cancellation gives the turn up.
     */
    <T> Mono<T> run(Supplier<Mono<T>> request) {
        return Mono.usingWhen(waitForTurn(), done -> Mono.defer(request), done -> Mono.fromRunnable(done), (done, error) -> Mono.fromRunnable(done),
                done -> Mono.fromRunnable(done));
    }

    private Mono<Runnable> waitForTurn() {
        return Mono.create(sink -> {
            var turn = new Turn(sink);
            sink.onCancel(() -> turn.abandoned.set(true));
            queue.emitNext(turn, Sinks.EmitFailureHandler.busyLooping(Duration.ofSeconds(1)));
        });
    }

    @PreDestroy
    void close() {
        worker.dispose();
    }
}
