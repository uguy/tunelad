package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.track.TrackService;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Runs the enrichment of a Track again on request, in the background, as the one after an upload does. */
@Slf4j
@Component
public class TrackEnrichment {

    private final TrackService tracks;

    private final EnrichmentPipeline pipeline;

    TrackEnrichment(TrackService tracks, EnrichmentPipeline pipeline) {
        this.tracks = tracks;
        this.pipeline = pipeline;
    }

    /**
     * Starts the enrichment of the Track and completes without waiting for it; fails with 404 for an unknown Track. What
     * is empty is filled, nothing else changes, and a failure is logged, never raised.
     */
    public Mono<Void> start(String trackId) {
        return tracks.findById(trackId)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + trackId)))
                .doOnNext(track -> pipeline.enrich(track)
                        .doOnError(error -> log.warn("Enrichment of track {} failed: {}", trackId, error.toString()))
                        .onErrorComplete()
                        .subscribeOn(Schedulers.boundedElastic())
                        .subscribe())
                .then();
    }
}
