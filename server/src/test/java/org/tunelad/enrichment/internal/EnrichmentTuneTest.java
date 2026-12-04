package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.tunelad.account.AccountRef;
import org.tunelad.track.ArtistService;
import org.tunelad.track.PerformanceDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.command.FillTune;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Enrichment's Tune finding: what it stores and fills for a Track, and what it leaves alone. */
class EnrichmentTuneTest {

    private static final String ABC = "X:1\nT:The Kesh\nM:6/8\nL:1/8\nK:G\nGAB|";

    private final TrackService tracks = mock(TrackService.class);

    private final ArtistService artistService = mock(ArtistService.class);
    private final TuneCatalog catalog = mock(TuneCatalog.class);

    @BeforeEach
    void commandsSucceed() {
        when(tracks.execute(any(FillAlbum.class))).thenReturn(Mono.empty());
        when(artistService.execute(any(ClassifyArtist.class))).thenReturn(Mono.empty());
        when(artistService.findArtist(any())).thenReturn(Mono.empty());
        when(catalog.execute(any(FillTune.class))).thenReturn(Mono.empty());
    }

    private static TuneDTO tune(String id, String author, String abc) {
        return tune(id, author, abc, null);
    }

    private static TuneDTO tune(String id, String author, String abc, String key) {
        return new TuneDTO(id, "The Kesh", List.of(), author, DanceType.JIG, key, 27, abc);
    }

    private static PerformanceDTO performance(String tuneId) {
        return new PerformanceDTO(1, tuneId, tuneId == null ? null : "The Kesh", DanceType.JIG, 0, null, null, null, null, "The Kesh");
    }

    private static TrackDTO track(PerformanceDTO... performances) {
        return new TrackDTO("t1", "Jigs", "Dervish", "Live in Palma", null, null, new TrackOwner("alice", "Alice"), null,
                List.of(performances), false, "a1", 2, false);
    }

    /** A source that lists tune 27 for the second track of the album. */
    private static EnrichmentSource listing(String id, Flux<TuneFinding> findings) {
        return new EnrichmentSource() {
            public String id() {
                return id;
            }

            public Mono<AlbumFinding> findAlbum(String artist, String title) {
                return Mono.empty();
            }

            public Mono<ArtistFinding> findArtist(String name) {
                return Mono.empty();
            }

            public Flux<TuneFinding> findTunes(String artist, String album, int position) {
                return position == 2 ? findings : Flux.empty();
            }
        };
    }

    private void enrich(TrackDTO track, EnrichmentSource... sources) {
        new EnrichmentPipeline(List.of(sources), tracks, artistService, null, null, catalog, Duration.ofMillis(300)).enrich(track).block();
    }

    @Test
    void a_missing_tune_is_stored_for_the_owner_and_its_gaps_filled() {
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.just(tune("k1", null, null)));

        enrich(track(performance(null)), listing("thesession", Flux.just(new TuneFinding(27, "Trad.", ABC))));

        var owner = ArgumentCaptor.forClass(AccountRef.class);
        verify(catalog).findOrImport(owner.capture(), eq(27));
        assertThat(owner.getValue().id()).isEqualTo("alice");
        verify(catalog).execute(new FillTune("k1", "Trad.", ABC));
    }

    @Test
    void a_found_usual_key_is_passed_on_to_fill_the_tune() {
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.just(tune("k1", null, null)));

        enrich(track(performance(null)), listing("irishtune", Flux.just(new TuneFinding(27, null, null, "Edorian"))));

        verify(catalog).execute(new FillTune("k1", null, null, "Edorian"));
    }

    @Test
    void a_resolved_tune_lacking_its_author_is_filled_but_not_linked() {
        when(catalog.findAllById(any())).thenReturn(Flux.just(tune("k1", null, ABC)));
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.just(tune("k1", null, ABC)));

        enrich(track(performance("k1")), listing("thesession", Flux.just(new TuneFinding(27, "Trad.", null))));

        verify(catalog).execute(new FillTune("k1", "Trad.", null));
        verify(tracks, never()).execute(any(org.tunelad.track.command.ProposePerformances.class));
        verify(tracks, never()).execute(any(org.tunelad.track.command.UpdateTrackCommand.class));
    }

    @Test
    void a_tune_missing_only_its_key_is_looked_up() {
        when(catalog.findAllById(any())).thenReturn(Flux.just(tune("k1", "Trad.", ABC)));
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.just(tune("k1", "Trad.", ABC)));
        var asked = new java.util.concurrent.atomic.AtomicInteger();

        enrich(track(performance("k1")), listing("thesession", Flux.defer(() -> {
            asked.incrementAndGet();
            return Flux.just(new TuneFinding(27, "Other", ABC));
        })));

        assertThat(asked.get()).isEqualTo(1);
    }

    @Test
    void tunes_with_an_author_a_transcription_and_a_key_are_not_looked_up() {
        when(catalog.findAllById(any())).thenReturn(Flux.just(tune("k1", "Trad.", ABC, "D")));
        var asked = new java.util.concurrent.atomic.AtomicInteger();

        enrich(track(performance("k1")), listing("thesession", Flux.defer(() -> {
            asked.incrementAndGet();
            return Flux.just(new TuneFinding(27, "Other", ABC));
        })));

        assertThat(asked.get()).isZero();
        verify(catalog, never()).findOrImport(any(), anyInt());
    }

    @Test
    void an_unreachable_source_is_skipped_for_the_next() {
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.just(tune("k1", null, null)));

        enrich(track(performance(null)),
                listing("down", Flux.error(new IllegalStateException("unreachable"))),
                listing("thesession", Flux.just(new TuneFinding(27, null, ABC))));

        verify(catalog).execute(new FillTune("k1", null, ABC));
    }

    @Test
    void an_unreachable_source_alone_stores_nothing_and_does_not_fail() {
        enrich(track(performance(null)), listing("down", Flux.error(new IllegalStateException("unreachable"))));

        verify(catalog, never()).findOrImport(any(), anyInt());
        verify(catalog, never()).execute(any(FillTune.class));
    }

    @Test
    void a_track_with_no_place_on_an_album_is_not_asked() {
        var loose = new TrackDTO("t1", "Jigs", "Dervish", "Live in Palma", null, null, new TrackOwner("alice", "Alice"), null,
                List.of(performance(null)), false, "a1", null, false);

        enrich(loose, listing("thesession", Flux.just(new TuneFinding(27, null, ABC))));

        verify(catalog, never()).findOrImport(any(), anyInt());
    }

    @Test
    void a_tune_thesession_cannot_provide_is_skipped_and_the_others_still_handled() {
        when(catalog.findOrImport(any(), eq(27))).thenReturn(Mono.error(new IllegalStateException("database down")));
        when(catalog.findOrImport(any(), eq(28))).thenReturn(Mono.just(tune("k2", null, null)));

        enrich(track(performance(null)), listing("thesession", Flux.just(new TuneFinding(27, null, ABC), new TuneFinding(28, null, ABC))));

        verify(catalog).execute(new FillTune("k2", null, ABC));
    }
}
