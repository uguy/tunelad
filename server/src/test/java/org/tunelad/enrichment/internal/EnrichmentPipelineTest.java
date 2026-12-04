package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.tunelad.track.ArtistService;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The enrichment spec's "Sources answer in a fixed order" and "Enrichment runs in the background". */
class EnrichmentPipelineTest {

    private static final LocalDate DATE = LocalDate.of(2001, 5, 1);

    private final TrackService tracks = mock(TrackService.class);

    private final ArtistService artistService = mock(ArtistService.class);

    @BeforeEach
    void commandsSucceed() {
        when(tracks.execute(any(FillAlbum.class))).thenReturn(Mono.empty());
        when(artistService.execute(any(ClassifyArtist.class))).thenReturn(Mono.empty());
        when(artistService.findArtist(any())).thenReturn(Mono.empty());
    }

    /** A source that answers the same for every lookup, counting how often it is asked. */
    private static class FakeSource implements EnrichmentSource {
        final String id;
        final Mono<AlbumFinding> album;
        final Mono<ArtistFinding> artist;
        final AtomicInteger asked = new AtomicInteger();

        FakeSource(String id, Mono<AlbumFinding> album, Mono<ArtistFinding> artist) {
            this.id = id;
            this.album = album;
            this.artist = artist;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Mono<AlbumFinding> findAlbum(String artist, String title) {
            return Mono.defer(() -> {
                asked.incrementAndGet();
                return album;
            });
        }

        @Override
        public Mono<ArtistFinding> findArtist(String name) {
            return Mono.defer(() -> {
                asked.incrementAndGet();
                return artist;
            });
        }
    }

    private static FakeSource knows(String id, LocalDate date, ArtistKind kind) {
        return new FakeSource(id, Mono.just(new AlbumFinding(date, null)), Mono.just(new ArtistFinding(kind, List.of("Paul Brock"))));
    }

    private static FakeSource knowsNothing(String id) {
        return new FakeSource(id, Mono.empty(), Mono.empty());
    }

    private static FakeSource failing(String id) {
        return new FakeSource(id, Mono.error(new IllegalStateException("unreachable")), Mono.error(new IllegalStateException("unreachable")));
    }

    private EnrichmentPipeline pipeline(EnrichmentSource... sources) {
        return new EnrichmentPipeline(List.of(sources), tracks, artistService, null, null, null, Duration.ofMillis(200));
    }

    private static TrackDTO track(boolean sessionRecording, String albumId) {
        return new TrackDTO("t1", "Reels", "Dervish", "Live in Palma", null, null, null, null, List.of(), false, albumId, null,
                sessionRecording);
    }

    @Test
    void a_failing_source_is_skipped() {
        var failing = failing("first");
        var second = knows("second", DATE, ArtistKind.BAND);

        pipeline(failing, second).enrich(track(false, "a1")).block();

        assertThat(failing.asked.get()).isEqualTo(2);
        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("second");
        assertThat(album.getValue().releaseDate()).isEqualTo(DATE);
        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().source()).isEqualTo("second");
    }

    @Test
    void a_slow_source_is_skipped() {
        var slow = new FakeSource("slow", Mono.never(), Mono.never());
        var second = knows("second", DATE, ArtistKind.BAND);

        pipeline(slow, second).enrich(track(false, "a1")).block(Duration.ofSeconds(5));

        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("second");
    }

    @Test
    void the_first_answer_wins_and_later_sources_are_not_asked() {
        var first = knows("first", DATE, ArtistKind.MUSICIAN);
        var second = knows("second", LocalDate.of(1999, 1, 1), ArtistKind.BAND);

        pipeline(first, second).enrich(track(false, "a1")).block();

        assertThat(second.asked.get()).isZero();
        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("first");
        assertThat(album.getValue().releaseDate()).isEqualTo(DATE);
        // It outranks the sources after it, not those before it
        assertThat(album.getValue().outranks()).isEqualTo(Set.of("second"));
        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().kind()).isEqualTo(ArtistKind.MUSICIAN);
    }

    @Test
    void an_empty_answer_falls_through_to_the_next_source() {
        var first = new FakeSource("first", Mono.just(new AlbumFinding(null, null)), Mono.just(new ArtistFinding(null, List.of())));
        var second = knows("second", DATE, ArtistKind.BAND);

        pipeline(first, knowsNothing("nothing"), second).enrich(track(false, "a1")).block();

        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("second");
    }

    @Test
    void nothing_is_stored_when_no_source_knows() {
        pipeline(knowsNothing("first"), failing("second")).enrich(track(false, "a1")).block();

        verify(tracks, never()).execute(any(FillAlbum.class));
        verify(artistService, never()).execute(any(ClassifyArtist.class));
    }

    @Test
    void a_session_recording_is_not_searched_for_an_album() {
        var source = knows("first", DATE, ArtistKind.BAND);

        pipeline(source).enrich(track(true, null)).block();

        verify(tracks, never()).execute(any(FillAlbum.class));
        // Its Artist is still looked up
        verify(artistService).execute(any(ClassifyArtist.class));
    }

    @Test
    void a_failing_command_never_propagates() {
        when(tracks.execute(any(FillAlbum.class))).thenReturn(Mono.error(new IllegalStateException("database down")));

        pipeline(knows("first", DATE, ArtistKind.BAND)).enrich(track(false, "a1")).block();

        // The Artist is still classified
        verify(artistService).execute(any(ClassifyArtist.class));
    }

    @Test
    void no_source_configured_does_nothing() {
        pipeline().enrich(track(false, "a1")).block();

        verify(tracks, never()).execute(any(FillAlbum.class));
    }

    private static ArtistDTO artist(ArtistKind kind, String... members) {
        return new ArtistDTO("a1", "Dervish", kind, kind == null ? null : "declared",
                java.util.Arrays.stream(members).map(name -> new ArtistDTO.Ref("m-" + name, name, null, null)).toList(), List.of(),
                null, null, List.of(), null, null, null, java.util.Map.of(), 0, 0, 0);
    }

    @Test
    void a_band_with_members_is_not_asked_about() {
        when(artistService.findArtist("Dervish")).thenReturn(Mono.just(artist(ArtistKind.BAND, "Cathy Jordan")));
        var source = knows("first", DATE, ArtistKind.BAND);

        pipeline(source).enrich(track(false, null)).block();

        assertThat(source.asked.get()).isZero();
        verify(artistService, never()).execute(any(ClassifyArtist.class));
    }

    @Test
    void a_band_without_members_or_an_unclassified_artist_is_asked_about() {
        when(artistService.findArtist("Dervish")).thenReturn(Mono.just(artist(ArtistKind.BAND)));
        var source = knows("first", DATE, ArtistKind.BAND);

        pipeline(source).enrich(track(false, null)).block();

        verify(artistService).execute(any(ClassifyArtist.class));
        when(artistService.findArtist("Dervish")).thenReturn(Mono.just(artist(null)));
        pipeline(source).enrich(track(false, null)).block();
        verify(artistService, org.mockito.Mockito.times(2)).execute(any(ClassifyArtist.class));
    }

    @Test
    void declared_bands_are_asked_before_an_external_source() {
        var declared = new FakeSource("declared-bands", Mono.empty(), Mono.just(new ArtistFinding(ArtistKind.BAND, List.of("Matt Molloy"))));
        var external = knows("thesession", DATE, ArtistKind.BAND);

        pipeline(declared, external).enrich(track(false, null)).block();

        assertThat(external.asked.get()).isZero();
        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().source()).isEqualTo("declared-bands");
        assertThat(artist.getValue().members()).containsExactly("Matt Molloy");
        // A later external value never replaces it
        assertThat(artist.getValue().outranks()).isEqualTo(Set.of("thesession"));
    }

    @Test
    void the_next_source_is_asked_when_declared_bands_know_nothing() {
        var external = knows("thesession", DATE, ArtistKind.BAND);

        pipeline(knowsNothing("declared-bands"), external).enrich(track(false, null)).block();

        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().source()).isEqualTo("thesession");
    }

    @Test
    void musicbrainz_is_asked_first_of_the_external_sources() {
        var musicbrainz = knows("musicbrainz", DATE, ArtistKind.BAND);
        var irishtune = knows("irishtune", LocalDate.of(1999, 1, 1), ArtistKind.MUSICIAN);

        pipeline(knowsNothing("declared-bands"), musicbrainz, knowsNothing("thesession"), irishtune).enrich(track(false, "a1")).block();

        assertThat(irishtune.asked.get()).isZero();
        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("musicbrainz");
        assertThat(album.getValue().releaseDate()).isEqualTo(DATE);
        assertThat(album.getValue().outranks()).isEqualTo(Set.of("thesession", "irishtune"));
    }

    @Test
    void a_declared_band_is_asked_before_musicbrainz() {
        var musicbrainz = knows("musicbrainz", DATE, ArtistKind.BAND);
        var declared = new FakeSource("declared-bands", Mono.empty(), Mono.just(new ArtistFinding(ArtistKind.BAND, List.of("Matt Molloy"))));

        pipeline(declared, musicbrainz).enrich(track(false, "a1")).block();

        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().source()).isEqualTo("declared-bands");
    }

    @Test
    void musicbrainz_is_never_asked_for_a_tunes_details() {
        // The pipeline asks for Tunes through findTunes, which MusicBrainz leaves at its empty default
        var source = new MusicBrainzSource("http://localhost:1", "http://localhost:1", Duration.ofSeconds(1), "https://example.org", "1", new MusicBrainzGate());

        assertThat(source.findTunes("Dervish", "Live in Palma", 1).collectList().block()).isEmpty();
        assertThat(source.findKey("Cooley's", org.tunelad.tune.DanceType.REEL).block()).isNull();
    }

    @Test
    void irishtune_is_asked_after_thesession_and_before_wikipedia() {
        var irishtune = knows("irishtune", DATE, ArtistKind.BAND);
        var wikipedia = knows("wikipedia", LocalDate.of(1999, 1, 1), ArtistKind.MUSICIAN);

        pipeline(knowsNothing("declared-bands"), knowsNothing("thesession"), irishtune, wikipedia).enrich(track(false, "a1")).block();

        assertThat(wikipedia.asked.get()).isZero();
        var album = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks).execute(album.capture());
        assertThat(album.getValue().source()).isEqualTo("irishtune");
        assertThat(album.getValue().outranks()).isEqualTo(Set.of("wikipedia"));
        var artist = ArgumentCaptor.forClass(ClassifyArtist.class);
        verify(artistService).execute(artist.capture());
        assertThat(artist.getValue().source()).isEqualTo("irishtune");
    }

    @Test
    void irishtune_never_replaces_what_an_earlier_source_found() {
        var thesession = knows("thesession", DATE, ArtistKind.BAND);
        var irishtune = knows("irishtune", LocalDate.of(1999, 1, 1), ArtistKind.MUSICIAN);

        pipeline(knowsNothing("declared-bands"), thesession, irishtune).enrich(track(false, "a1")).block();

        assertThat(irishtune.asked.get()).isZero();
    }

    @Test
    void a_session_recording_is_not_asked_of_irishtune_for_an_album() {
        var irishtune = new FakeSource("irishtune", Mono.just(new AlbumFinding(DATE, null)), Mono.empty());

        pipeline(irishtune).enrich(track(true, "a1")).block();

        verify(tracks, never()).execute(any(FillAlbum.class));
    }
}
