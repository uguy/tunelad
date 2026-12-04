package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.tunelad.media.CoverStore;
import org.tunelad.track.ArtistService;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The enrichment spec's "Covers are copied, not hotlinked" and "Found values never replace declared ones". */
class EnrichmentCoverTest {

    private static final URI SOURCE_URL = URI.create("https://covers.example/dervish/palma.jpg");
    private static final byte[] BYTES = {1, 2, 3};

    private final TrackService tracks = mock(TrackService.class);

    private final ArtistService artistService = mock(ArtistService.class);
    private final CoverFetcher fetcher = mock(CoverFetcher.class);
    private final CoverStore store = mock(CoverStore.class);

    @BeforeEach
    void commandsSucceed() {
        when(artistService.execute(any(ClassifyArtist.class))).thenReturn(Mono.empty());
        when(artistService.findArtist(any())).thenReturn(Mono.empty());
        when(store.store(any(), any(), any())).thenReturn(Mono.empty());
        when(fetcher.fetch(SOURCE_URL)).thenReturn(Mono.just(new CoverFetcher.Image(BYTES, "image/jpeg")));
    }

    private static AlbumDTO album(String coverUrl, String coverSource) {
        return new AlbumDTO("a1", "Live in Palma", "Dervish", "d1", coverUrl, null, coverSource, null, null, java.util.Map.of(), List.of());
    }

    private void albumIs(AlbumDTO album) {
        when(tracks.execute(any(FillAlbum.class))).thenReturn(Mono.just(album));
    }

    private static EnrichmentSource finds(String id, URI cover) {
        return new EnrichmentSource() {
            public String id() {
                return id;
            }

            public Mono<AlbumFinding> findAlbum(String artist, String title) {
                return Mono.just(new AlbumFinding(null, cover));
            }

            public Mono<ArtistFinding> findArtist(String name) {
                return Mono.empty();
            }
        };
    }

    private void enrich(EnrichmentSource... sources) {
        new EnrichmentPipeline(List.of(sources), tracks, artistService, fetcher, store, null, Duration.ofSeconds(1))
                .enrich(new TrackDTO("t1", "Reels", "Dervish", "Live in Palma", null, null, null, null, List.of(), false, "a1", null, false))
                .block();
    }

    @Test
    void a_found_cover_is_copied_and_the_app_url_is_stored() {
        albumIs(album(null, null));

        enrich(finds("thesession", SOURCE_URL));

        verify(store).store("a1", BYTES, "image/jpeg");
        var commands = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks, org.mockito.Mockito.times(2)).execute(commands.capture());
        var cover = commands.getAllValues().get(1);
        assertThat(cover.albumId()).isEqualTo("a1");
        assertThat(cover.coverUrl()).isEqualTo("/api/albums/a1/cover");
        assertThat(cover.source()).isEqualTo("thesession");
    }

    @Test
    void a_cover_found_by_wikipedia_is_copied_with_wikipedia_as_its_source() {
        albumIs(album(null, null));

        enrich(finds("thesession", null), finds("wikipedia", SOURCE_URL));

        verify(store).store("a1", BYTES, "image/jpeg");
        var commands = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks, org.mockito.Mockito.times(2)).execute(commands.capture());
        assertThat(commands.getAllValues().get(1).source()).isEqualTo("wikipedia");
    }

    @Test
    void the_source_url_is_never_stored() {
        albumIs(album(null, null));

        enrich(finds("thesession", SOURCE_URL));

        var commands = ArgumentCaptor.forClass(FillAlbum.class);
        verify(tracks, org.mockito.Mockito.atLeastOnce()).execute(commands.capture());
        assertThat(commands.getAllValues()).allSatisfy(command ->
                assertThat(String.valueOf(command.coverUrl())).doesNotContain("covers.example"));
    }

    @Test
    void a_declared_cover_is_kept_and_nothing_is_downloaded() {
        albumIs(album("https://mine.example/cover.png", "declared"));

        enrich(finds("thesession", SOURCE_URL));

        verify(fetcher, never()).fetch(any());
        verify(store, never()).store(any(), any(), any());
        verify(tracks).execute(any(FillAlbum.class));
    }

    @Test
    void a_cover_found_by_a_higher_priority_source_is_kept() {
        // "first" ranks before "second": what first found is not replaced by second
        albumIs(album("/api/albums/a1/cover", "first"));
        var first = new EnrichmentSource() {
            public String id() {
                return "first";
            }

            public Mono<AlbumFinding> findAlbum(String artist, String title) {
                return Mono.empty();
            }

            public Mono<ArtistFinding> findArtist(String name) {
                return Mono.empty();
            }
        };

        enrich(first, finds("second", SOURCE_URL));

        verify(fetcher, never()).fetch(any());
        verify(store, never()).store(any(), any(), any());
    }

    @Test
    void a_cover_found_by_a_lower_priority_source_is_replaced() {
        albumIs(album("/api/albums/a1/cover", "second"));

        enrich(finds("first", SOURCE_URL), finds("second", URI.create("https://other.example/x.jpg")));

        verify(store).store(eq("a1"), eq(BYTES), eq("image/jpeg"));
    }

    @Test
    void a_cover_that_cannot_be_copied_is_left_out() {
        albumIs(album(null, null));
        when(fetcher.fetch(SOURCE_URL)).thenReturn(Mono.empty());

        enrich(finds("thesession", SOURCE_URL));

        verify(store, never()).store(any(), any(), any());
        verify(tracks).execute(any(FillAlbum.class));
    }

    @Test
    void a_failing_store_does_not_fail_enrichment() {
        albumIs(album(null, null));
        when(store.store(any(), any(), any())).thenReturn(Mono.error(new IllegalStateException("database down")));

        enrich(finds("thesession", SOURCE_URL));

        verify(tracks).execute(any(FillAlbum.class));
    }
}
