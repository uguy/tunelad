package org.tunelad.media.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DerivedAudioComputerTest {

    private final ChunkedMediaStore store = mock(ChunkedMediaStore.class);
    private final Media media = mock(Media.class);
    private final StubKind kind = new StubKind();
    private final DerivedAudioComputer computer = new DerivedAudioComputer(store, kind);

    @BeforeEach
    void audioIsStored() {
        when(store.find("a")).thenReturn(Mono.just(media));
    }

    @Test
    void does_not_make_what_the_kind_does_not_want() {
        kind.wanted = false;

        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.made).isEmpty();
        assertThat(kind.failed).isEmpty();
    }

    @Test
    void does_nothing_when_the_audio_is_gone() {
        when(store.find("a")).thenReturn(Mono.empty());

        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.made).isEmpty();
        assertThat(kind.failed).isEmpty();
    }

    @Test
    void makes_wanted_audio() {
        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.made).containsExactly("a");
        assertThat(kind.failed).isEmpty();
    }

    @Test
    void fails_audio_that_cannot_be_decoded() {
        kind.error = new UndecodableAudioException("not audio");

        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.failed).containsExactly("a");
    }

    @Test
    void stays_pending_without_ffmpeg() {
        kind.error = new FfmpegUnavailableException("no ffmpeg", null);

        StepVerifier.create(computer.compute("a")).verifyComplete();
        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.made).isEmpty();
        assertThat(kind.failed).isEmpty();
    }

    @Test
    void leaves_audio_another_instance_is_making() {
        kind.error = new DuplicateKeyException("duplicate");

        StepVerifier.create(computer.compute("a")).verifyComplete();

        assertThat(kind.made).isEmpty();
        assertThat(kind.failed).isEmpty();
    }

    @Test
    void backfill_goes_through_the_pending_keys_one_at_a_time() {
        kind.pending = List.of("a", "b", "c");
        when(store.find("b")).thenReturn(Mono.just(media));
        when(store.find("c")).thenReturn(Mono.just(media));
        kind.makeDelay = true;
        var backfill = new DerivedAudioBackfill(kind, computer::compute) { };

        StepVerifier.create(backfill.run()).expectNext(3L).verifyComplete();

        assertThat(kind.made).containsExactly("a", "b", "c");
        assertThat(kind.maxConcurrent.get()).isEqualTo(1);
    }

    private static class StubKind implements DerivedAudioKind {
        boolean wanted = true;
        boolean makeDelay;
        RuntimeException error;
        List<String> pending = List.of();
        final List<String> made = new ArrayList<>();
        final List<String> failed = new ArrayList<>();
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger maxConcurrent = new AtomicInteger();

        @Override
        public String name() {
            return "stub";
        }

        @Override
        public Mono<Boolean> wants(String key) {
            return Mono.just(wanted);
        }

        @Override
        public Mono<Void> make(String key, Media media) {
            if (error != null) {
                return Mono.error(error);
            }
            return Mono.defer(() -> {
                maxConcurrent.accumulateAndGet(running.incrementAndGet(), Math::max);
                made.add(key);
                return makeDelay ? Mono.delay(java.time.Duration.ofMillis(10)).then() : Mono.<Void>empty();
            }).doOnTerminate(running::decrementAndGet);
        }

        @Override
        public Mono<Void> fail(String key) {
            failed.add(key);
            return Mono.empty();
        }

        @Override
        public Flux<String> pendingKeys() {
            return Flux.fromIterable(pending);
        }
    }
}
