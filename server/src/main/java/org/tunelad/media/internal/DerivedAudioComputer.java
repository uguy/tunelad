package org.tunelad.media.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Makes one kind of derived audio: only when the kind wants it and the audio is still stored, and never bringing back
 * deleted audio.
 * <p>
 * Audio that cannot be decoded is saved as failed. Without ffmpeg nothing is saved, so the outcome stays pending (with
 * a single warning) and the startup backfill makes it once ffmpeg is installed. When another application instance is
 * already making it (every replica backfills at startup), the audio is left to it.
 */
@Slf4j
class DerivedAudioComputer {

    private final ChunkedMediaStore store;
    private final DerivedAudioKind kind;
    private final AtomicBoolean ffmpegMissingReported = new AtomicBoolean();

    DerivedAudioComputer(ChunkedMediaStore store, DerivedAudioKind kind) {
        this.store = store;
        this.kind = kind;
    }

    Mono<Void> compute(String key) {
        return kind.wants(key)
                .filter(wanted -> wanted)
                .flatMap(wanted -> store.find(key))
                .flatMap(media -> kind.make(key, media)
                        .onErrorResume(DuplicateKeyException.class, error -> {
                            log.debug("The {} of audio {} is being made by another instance", kind.name(), key);
                            return Mono.empty();
                        })
                        .onErrorResume(UndecodableAudioException.class, error -> {
                            log.info("No {} for audio {}: {}", kind.name(), key, error.getMessage());
                            return kind.fail(key);
                        })
                        .onErrorResume(FfmpegUnavailableException.class, error -> {
                            if (ffmpegMissingReported.compareAndSet(false, true)) {
                                log.warn("The {} of audio stays pending: {}", kind.name(), error.getMessage());
                            }
                            return Mono.empty();
                        }))
                .doOnSuccess(ignored -> log.debug("The {} of audio {} is done", kind.name(), key))
                .then();
    }
}
