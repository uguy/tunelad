package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.reactive.function.BodyInserters;
import org.tunelad.AbstractApiTest;
import org.tunelad.media.TestAudio;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.internal.TuneSource;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The enrichment spec end to end, through the whole application: an upload stores its Artist and Album, a stub source
 * fills what it finds in the background, found values never replace declared ones, the live stream announces the
 * changes, and a source that cannot be reached leaves the upload as it was.
 */
@Import(EnrichmentEndToEndTest.Stubs.class)
@TestPropertySource(properties = "tunelad.enrichment.sources=stub")
class EnrichmentEndToEndTest extends AbstractApiTest {

    private static final AtomicBoolean UNREACHABLE = new AtomicBoolean();

    @TestConfiguration
    static class Stubs {
        /** The stub source: knows a release date and a Band for Dervish, and Cooley's (tune 27) on track 1. */
        @Bean
        EnrichmentSource stubSource() {
            return new EnrichmentSource() {
                public String id() {
                    return "stub";
                }

                public Mono<AlbumFinding> findAlbum(String artist, String title) {
                    return unreachable().then(Mono.just(new AlbumFinding(LocalDate.of(1999, 5, 1), null)));
                }

                public Mono<ArtistFinding> findArtist(String name) {
                    return unreachable().then(Mono.just(new ArtistFinding(ArtistKind.BAND, List.of("Cathy Jordan"))));
                }

                public Flux<TuneFinding> findTunes(String artist, String album, int position) {
                    return unreachable().thenMany(Flux.just(new TuneFinding(27, "Someone Else", "X:1\nT:Cooley's\nK:Edor\nEBBA|")));
                }

                private Mono<Void> unreachable() {
                    return Mono.defer(() -> UNREACHABLE.get() ? Mono.error(new IllegalStateException("unreachable")) : Mono.empty());
                }
            };
        }

        /** thesession.org knows tune 27, Cooley's, by Trad. */
        @Bean
        @Primary
        TuneSource tuneSource() {
            return id -> id == 27 ? Mono.just(new TuneSource.SourceTune(27, "Cooley's", List.of(), "Trad.", DanceType.REEL, "Edorian",
                    "X:1\nT:Cooley's\nM:4/4\nK:Edor\nEBBA B2 EB|")) : Mono.empty();
        }
    }

    @Autowired
    TrackService tracks;

    @Autowired
    TuneCatalog catalog;

    private final List<Disposable> streams = new CopyOnWriteArrayList<>();

    @BeforeEach
    void sourceIsReachable() {
        UNREACHABLE.set(false);
    }

    @org.junit.jupiter.api.AfterEach
    void closeStreams() {
        streams.forEach(Disposable::dispose);
        streams.clear();
    }

    /** The live stream, as an anonymous browser would follow it: the "name:data" of what it receives. */
    private List<String> follow() {
        var received = new CopyOnWriteArrayList<String>();
        var result = client.get().uri("/api/live").accept(MediaType.TEXT_EVENT_STREAM).exchange()
                .returnResult(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
        streams.add(result.getResponseBody().filter(event -> event.event() != null)
                .subscribe(event -> received.add(event.event() + ":" + event.data()), error -> { }));
        return received;
    }

    private static boolean announced(List<String> stream, String name, String id) {
        return stream.stream().anyMatch(line -> line.startsWith(name + ":") && line.contains("\"" + id + "\""));
    }

    private TrackDTO uploadTagged(Map<String, String> tags, Map<String, String> parts) {
        var all = new HashMap<>(parts);
        all.put("setId", null);
        return uploadFile(all, named("a.mp3", TestAudio.tagged("mp3", tags))).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    private AlbumDTO album(String id) {
        return client.get().uri("/api/albums/{id}", id).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private ArtistDTO artist(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    @Test
    void an_upload_stores_its_artist_and_album_and_a_source_fills_them_in_the_background() {
        var live = follow();

        var uploaded = uploadTagged(Map.of(), Map.of("title", "Reels", "artist", "Dervish", "album", "Live in Palma"));

        // Stored with the upload, before any source is asked
        assertThat(uploaded.albumId()).isNotNull();
        assertThat(count("track_artists", null)).isEqualTo(1);
        assertThat(album(uploaded.albumId()).tracks()).extracting(TrackDTO::id).containsExactly(uploaded.id());

        // Found afterwards, with the source as provenance
        await().atMost(Duration.ofSeconds(20)).until(() -> album(uploaded.albumId()).releaseDate() != null);
        var filled = album(uploaded.albumId());
        assertThat(filled.releaseDate()).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(filled.releaseDateSource()).isEqualTo("stub");
        var dervish = artist(filled.artistId());
        assertThat(dervish.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(dervish.kindSource()).isEqualTo("stub");
        assertThat(dervish.members()).extracting(ArtistDTO.Ref::name).containsExactly("Cathy Jordan");

        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", uploaded.albumId()));
    }

    @Test
    void a_found_value_never_replaces_a_declared_one() {
        var album = client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("title", "Live in Palma", "artist", "Dervish", "releaseDate", "2001-02-03"))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();

        uploadTagged(Map.of(), Map.of("title", "Reels", "artist", "Dervish", "album", "Live in Palma"));

        // The Artist is filled last of the two: once it is, the Album has been asked about too
        await().atMost(Duration.ofSeconds(20)).until(() -> artist(album(album.id()).artistId()).kind() != null);
        var kept = album(album.id());
        assertThat(kept.releaseDate()).isEqualTo(LocalDate.of(2001, 2, 3));
        assertThat(kept.releaseDateSource()).isEqualTo("declared");
    }

    @Test
    void a_tune_found_for_a_place_on_an_album_is_stored_and_filled() {
        var live = follow();
        var created = client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", "Live in Palma", "artist", "Dervish"))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
        var place = tracks.execute(new AddCatalogueTrack(created.id(), "Reels", 1,
                List.of(new AddCatalogueTrack.Listed("Cooley's", null)), accountOf(UPLOADER_TOKEN))).block(Duration.ofSeconds(30));

        // The audio makes it an ordinary Track, on its place of the Album: that is what asks the source for Tunes
        var builder = new MultipartBodyBuilder();
        builder.part("file", new ClassPathResource(KNEES_UP_MP3));
        client.post().uri("/api/tracks/{id}/audio", place.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.MULTIPART_FORM_DATA).body(BodyInserters.fromMultipartData(builder.build()))
                .exchange().expectStatus().isOk();

        await().atMost(Duration.ofSeconds(20)).until(() -> !catalog.findBySourceIds(List.of(27)).block().isEmpty());
        var stored = catalog.findBySourceIds(List.of(27)).block().get(27);
        assertThat(stored.name()).isEqualTo("Cooley's");
        assertThat(stored.abc()).startsWith("X:1");
        // The author the source gave on import is a declared one: the finding's is not taken
        assertThat(stored.author()).isEqualTo("Trad.");
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "tune.changed", stored.id()));
    }

    @Test
    void an_unreachable_source_leaves_the_upload_successful() {
        UNREACHABLE.set(true);
        var live = follow();

        var uploaded = uploadTagged(Map.of(), Map.of("title", "Reels", "artist", "Dervish", "album", "Live in Palma"));

        assertThat(uploaded.albumId()).isNotNull();
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", uploaded.albumId()));
        // Enrichment ran after the event that announced the track: give it time to have tried, then check it found nothing
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10))
                .until(() -> album(uploaded.albumId()).releaseDate() == null);
        assertThat(artist(album(uploaded.albumId()).artistId()).kind()).isNull();
        assertThat(count("track_tracks", null)).isEqualTo(1);
    }
}
