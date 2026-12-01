package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The enrichment spec's "MusicBrainz is asked politely": one request at a time, a second apart, in virtual time. */
class MusicBrainzGateTest {

    private static long now() {
        return Schedulers.parallel().now(TimeUnit.MILLISECONDS);
    }

    @Test
    void two_concurrent_lookups_are_at_least_a_second_apart() {
        var starts = new CopyOnWriteArrayList<Long>();
        StepVerifier.withVirtualTime(() -> {
                    var gate = new MusicBrainzGate();
                    // A request of 100 ms, asked twice at the same moment
                    Mono<Long> request = Mono.defer(() -> {
                        starts.add(now());
                        return Mono.delay(Duration.ofMillis(100)).thenReturn(now());
                    });
                    return Flux.merge(gate.run(() -> request), gate.run(() -> request), gate.run(() -> request));
                })
                .thenAwait(Duration.ofSeconds(10))
                .expectNextCount(3)
                .verifyComplete();

        assertThat(starts).hasSize(3);
        assertThat(starts.get(1) - starts.get(0)).isGreaterThanOrEqualTo(1000);
        assertThat(starts.get(2) - starts.get(1)).isGreaterThanOrEqualTo(1000);
    }

    @Test
    void requests_never_run_in_parallel() {
        var running = new AtomicInteger();
        var most = new AtomicInteger();
        StepVerifier.withVirtualTime(() -> {
                    var gate = new MusicBrainzGate();
                    Mono<Integer> request = Mono.defer(() -> {
                        most.accumulateAndGet(running.incrementAndGet(), Math::max);
                        return Mono.delay(Duration.ofMillis(1500)).doFinally(signal -> running.decrementAndGet()).thenReturn(1);
                    });
                    return Flux.merge(gate.run(() -> request), gate.run(() -> request));
                })
                .thenAwait(Duration.ofSeconds(10))
                .expectNextCount(2)
                .verifyComplete();

        assertThat(most).hasValue(1);
    }

    @Test
    void a_failing_request_gives_its_turn_up_and_the_next_still_waits_a_second() {
        var starts = new CopyOnWriteArrayList<Long>();
        StepVerifier.withVirtualTime(() -> {
                    var gate = new MusicBrainzGate();
                    Mono<String> failing = Mono.defer(() -> {
                        starts.add(now());
                        return Mono.<String>error(new IllegalStateException("503"));
                    });
                    Mono<String> fine = Mono.fromSupplier(() -> {
                        starts.add(now());
                        return "ok";
                    });
                    return Flux.merge(gate.run(() -> failing).onErrorReturn("failed"), gate.run(() -> fine));
                })
                .thenAwait(Duration.ofSeconds(5))
                .expectNextCount(2)
                .verifyComplete();

        assertThat(starts.get(1) - starts.get(0)).isGreaterThanOrEqualTo(1000);
    }

    @Test
    void a_caller_that_gives_up_while_waiting_takes_no_turn() {
        var starts = new CopyOnWriteArrayList<Long>();
        StepVerifier.withVirtualTime(() -> {
                    var gate = new MusicBrainzGate();
                    Mono<Long> slow = Mono.defer(() -> Mono.delay(Duration.ofSeconds(3)).thenReturn(now()));
                    Mono<Long> fast = Mono.fromSupplier(() -> {
                        starts.add(now());
                        return now();
                    });
                    var first = gate.run(() -> slow);
                    // The second gives up after a second, still queued behind the first
                    var second = gate.run(() -> fast).timeout(Duration.ofSeconds(1)).onErrorReturn(-1L);
                    var third = gate.run(() -> fast);
                    return Flux.merge(first, second, third);
                })
                .thenAwait(Duration.ofSeconds(20))
                .expectNextCount(3)
                .verifyComplete();

        // Only the third ran, a second after the first ended (3 s): the abandoned one took no turn and no second
        assertThat(starts).hasSize(1);
        assertThat(starts.get(0)).isEqualTo(4000);
    }
}
