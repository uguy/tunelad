package org.tunelad.media.internal;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * One kind of data derived from stored audio (rendition, waveform): what is specific to it, while
 * {@link DerivedAudioComputer} owns the state machine they share.
 */
interface DerivedAudioKind {

    /** Names the kind in logs, in lower case and singular. */
    String name();

    /** Whether the audio still needs this kind made: the computer does nothing otherwise. */
    Mono<Boolean> wants(String key);

    /**
     * Does the ffmpeg work, then stores and announces the {@code READY} outcome, in a transaction of its own: the
     * startup backfill runs outside any transaction, and module listeners only hear about events published within one.
     *
     * @throws UndecodableAudioException when the audio cannot be decoded
     * @throws FfmpegUnavailableException when ffmpeg is missing
     * @throws org.springframework.dao.DuplicateKeyException when another instance is making it
     */
    Mono<Void> make(String key, Media media);

    /** Stores and announces the {@code FAILED} outcome, in a transaction of its own; the audio may be gone meanwhile. */
    Mono<Void> fail(String key);

    /** The keys the startup backfill goes through. */
    Flux<String> pendingKeys();
}
