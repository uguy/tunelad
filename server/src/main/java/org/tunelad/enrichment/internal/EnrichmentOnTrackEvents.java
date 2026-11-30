package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.event.NewTrackSaved;
import org.tunelad.track.event.TrackUpdated;

/**
 * Enriches a Track once it is saved or changed. It runs after the transaction that saved it committed, outside the
 * request: the response never waits for it. Running again is safe (stored values are filled only when empty).
 */
@Slf4j
@Component
class EnrichmentOnTrackEvents {

    private final EnrichmentPipeline pipeline;

    EnrichmentOnTrackEvents(EnrichmentPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @ApplicationModuleListener
    void on(NewTrackSaved event) {
        run(event.track());
    }

    @ApplicationModuleListener
    void on(TrackUpdated event) {
        run(event.track());
    }

    /** A failure is logged, not raised: the Track is fine without it, and the event would otherwise be retried. */
    private void run(TrackDTO track) {
        try {
            pipeline.enrich(track).block();
        } catch (RuntimeException error) {
            log.warn("Enrichment of track {} failed: {}", track.id(), error.toString());
        }
    }
}
