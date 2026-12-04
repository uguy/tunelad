package org.tunelad.media.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import reactor.core.publisher.Mono;

import java.util.function.Function;

/**
 * Makes, when the application starts, the derived audio of one kind that is still missing: audio stored before it
 * existed, while ffmpeg was missing, or whose processing the application stopped in the middle of.
 */
@Slf4j
abstract class DerivedAudioBackfill {

    private final DerivedAudioKind kind;
    private final Function<String, Mono<Void>> compute;

    DerivedAudioBackfill(DerivedAudioKind kind, Function<String, Mono<Void>> compute) {
        this.kind = kind;
        this.compute = compute;
    }

    /** Runs in the background: startup does not wait for it. */
    @EventListener(ApplicationReadyEvent.class)
    void onApplicationReady() {
        run().subscribe(
                count -> log.info("The {} backfill is done: {} audio(s) went through", kind.name(), count),
                error -> log.warn("The {} backfill stopped", kind.name(), error));
    }

    /**
     * Goes through the pending audio one at a time, so a large backlog does not start many ffmpeg processes at once;
     * emits how many it went through.
     */
    Mono<Long> run() {
        return kind.pendingKeys()
                .concatMap(key -> compute.apply(key).thenReturn(key))
                .count();
    }
}
