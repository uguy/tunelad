package org.tunelad.media.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.tunelad.infrastructure.SlowModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.event.WaveformComputed;
import reactor.core.publisher.Mono;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Computes the waveform of stored audio, and saves it as {@link WaveformStatus#READY} or {@link WaveformStatus#FAILED}.
 * <p>
 * Without ffmpeg the waveform stays {@link WaveformStatus#PENDING} (with a single warning), so that the startup
 * backfill computes it once ffmpeg is installed.
 */
@Slf4j
@Component
public class WaveformComputer {

    private final ChunkedMediaStore store;
    private final FfmpegPeakExtractor extractor;
    private final Waveforms waveforms;
    private final TransactionalEvents events;
    private final TransactionalOperator transactionalOperator;
    private final AtomicBoolean ffmpegMissingReported = new AtomicBoolean();

    WaveformComputer(ChunkedMediaStore store, FfmpegPeakExtractor extractor, Waveforms waveforms,
                     TransactionalEvents events,
                     @Qualifier(ReactiveTransactional.MANAGER) ReactiveTransactionManager transactionManager) {
        this.store = store;
        this.extractor = extractor;
        this.waveforms = waveforms;
        this.events = events;
        this.transactionalOperator = TransactionalOperator.create(transactionManager);
    }

    /**
     * Runs asynchronously on a task executor thread, after the transaction that stored the audio committed; the Event
     * Publication Registry marks the event as handled when the method returns, so it blocks until the waveform is
     * saved. This never runs on an event loop thread.
     */
    @SlowModuleListener
    void on(AudioStored event) {
        compute(event.key()).block();
    }

    /**
     * Computes and saves the waveform of the audio stored under the key. Does nothing when the audio is gone, such as
     * after a failed upload, and only updates an existing waveform, so it never brings back a deleted one.
     */
    public Mono<Void> compute(String key) {
        return store.find(key)
                .flatMap(media -> extractor.analyse(media.content(0, media.length() - 1))
                        .flatMap(analysis -> save(key, WaveformStatus.READY, Arrays.stream(analysis.peaks()).boxed().toList(),
                                (int) Math.round(analysis.durationSeconds())))
                        .onErrorResume(UndecodableAudioException.class, error -> {
                            log.info("No waveform for audio {}: {}", key, error.getMessage());
                            return save(key, WaveformStatus.FAILED, List.of(), null);
                        })
                        .onErrorResume(FfmpegUnavailableException.class, error -> {
                            if (ffmpegMissingReported.compareAndSet(false, true)) {
                                log.warn("Waveforms stay pending: {}", error.getMessage());
                            }
                            return Mono.empty();
                        }))
                .doOnSuccess(ignored -> log.debug("Waveform of audio {} computed", key))
                .then();
    }

    /**
     * Saves the outcome and announces it, in a transaction of its own: the startup backfill computes outside any
     * transaction, and module listeners only hear about events published within one. Nothing is announced when no
     * waveform was updated, such as after the audio was deleted.
     */
    private Mono<Void> save(String key, WaveformStatus status, List<Double> peaks, Integer durationSeconds) {
        return waveforms.complete(key, status, peaks, durationSeconds)
                .filter(updated -> updated > 0)
                .flatMap(updated -> events.publish(new WaveformComputed(key)))
                .as(transactionalOperator::transactional);
    }
}
