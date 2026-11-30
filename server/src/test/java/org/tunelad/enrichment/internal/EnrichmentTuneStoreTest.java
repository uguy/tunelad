package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.PerformanceDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.TrackService;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.internal.TuneSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.tunelad.tune.TuneCatalog;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enrichment's Tune finding against the real catalogue: a missing Tune is stored, an existing author is kept. */
@Import(EnrichmentTuneStoreTest.StubSource.class)
class EnrichmentTuneStoreTest extends AbstractApiTest {

    /** thesession.org knows tune 27, Cooley's. */
    @TestConfiguration
    static class StubSource {
        @Bean
        @Primary
        TuneSource tuneSource() {
            return id -> id == 27 ? Mono.just(new TuneSource.SourceTune(27, "Cooley's", List.of(), null, DanceType.REEL, "Edorian",
                    "X:1\nT:Cooley's\nM:4/4\nL:1/8\nK:Edor\nEBBA B2 EB|")) : Mono.empty();
        }
    }

    @Autowired
    TuneCatalog catalog;

    @Autowired
    TrackService tracks;

    private static EnrichmentSource finds(TuneFinding finding) {
        return new EnrichmentSource() {
            public String id() {
                return "thesession";
            }

            public Mono<AlbumFinding> findAlbum(String artist, String title) {
                return Mono.empty();
            }

            public Mono<ArtistFinding> findArtist(String name) {
                return Mono.empty();
            }

            public Flux<TuneFinding> findTunes(String artist, String album, int position) {
                return Flux.just(finding);
            }
        };
    }

    private void enrich(TuneFinding finding) {
        // A Performance that is unresolved is what makes the pipeline ask for tunes
        var track = new TrackDTO("t1", "Reels", "Dervish", "Live in Palma", null, null, new TrackOwner("alice", "Alice"), null,
                List.of(new PerformanceDTO(1, null, null, null, 0, null, null, null, null, "Cooley's")), false, null, 1, false);
        new EnrichmentPipeline(List.of(finds(finding)), tracks, null, null, catalog, Duration.ofSeconds(5)).enrich(track).block();
    }

    @Test
    void a_missing_tune_is_stored_with_its_transcription() {
        enrich(new TuneFinding(27, null, null));

        var stored = catalog.findBySourceIds(List.of(27)).block().get(27);
        assertThat(stored.name()).isEqualTo("Cooley's");
        assertThat(stored.abc()).startsWith("X:1");
        assertThat(count("tune_tunes", null)).isEqualTo(1);
    }

    @Test
    void an_empty_author_is_filled_and_a_declared_one_kept() {
        enrich(new TuneFinding(27, "Trad.", null));
        assertThat(catalog.findBySourceIds(List.of(27)).block().get(27).author()).isEqualTo("Trad.");

        enrich(new TuneFinding(27, "Someone Else", null));
        assertThat(catalog.findBySourceIds(List.of(27)).block().get(27).author()).isEqualTo("Trad.");
        assertThat(count("tune_tunes", null)).isEqualTo(1);
    }
}
