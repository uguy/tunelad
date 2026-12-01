package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.tunelad.infrastructure.Origin;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.ArtistChanged;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.event.TuneChanged;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The spec's "enriched when added", "enriched again when edited", "does not trigger itself" and "Lookups run one at a time",
 * through the whole application with stub sources and the background enrichment switched on.
 */
@TestPropertySource(properties = "tunelad.enrichment.automatic=true")
class AutomaticEnrichmentTest extends OnRequestTest {

    private static final String ABC = "X:1\nT:Cooley's\nM:4/4\nL:1/8\nK:Edor\nEBBA|";

    @Autowired
    TransactionalEvents events;

    @Autowired
    @Qualifier(ReactiveTransactional.MANAGER)
    ReactiveTransactionManager transactionManager;

    /** Publishes the event as the application does, in a transaction whose commit lets the listeners see it. */
    private void publish(Object event) {
        events.publish(event).as(TransactionalOperator.create(transactionManager)::transactional).block(Duration.ofSeconds(30));
    }

    private static ArtistFinding altan() {
        return new ArtistFinding(ArtistKind.BAND, List.of(), "Donegal", 1987, List.of(), URI.create("https://altan.example.org"), null, Map.of(), null);
    }

    private static List<String> starting(StubSource source, String prefix) {
        return source.calls.stream().filter(call -> call.startsWith(prefix)).toList();
    }

    /** Waits until the listeners of the events so far are done and the lane has had time to run what they queued. */
    private void settle() {
        await().pollDelay(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(30))
                .until(() -> count("event_publication", "completion_date IS NULL") == 0);
    }

    private ArtistDTO artistOf(AlbumDTO album) {
        return getArtist(album.artistId());
    }

    private void putAlbum(String id, Map<String, Object> body) {
        client.put().uri("/api/albums/{id}", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isOk();
    }

    private void putProfile(String artistId, Map<String, Object> body) {
        client.put().uri("/api/artists/{id}/profile", artistId).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange().expectStatus().isOk();
    }

    private AlbumDTO albumWithoutTracks(String id) {
        var album = getAlbum(id);
        return new AlbumDTO(album.id(), album.title(), album.artist(), album.artistId(), album.coverUrl(), album.releaseDate(), album.coverSource(),
                album.releaseDateSource(), album.description(), album.detailSources(), List.of());
    }

    // --- Albums, Artists and Tunes are enriched when added -------------------------------------------------------

    @Test
    void a_new_artist_gets_its_empty_details_in_the_background_each_marked_with_its_source() {
        STUB.artist = altan();

        var album = album("Harvest Storm", "Altan");

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var artist = artistOf(album);
            assertThat(artist.kind()).isEqualTo(ArtistKind.BAND);
            assertThat(artist.origin()).isEqualTo("Donegal");
            assertThat(artist.activeSince()).isEqualTo(1987);
            assertThat(artist.detailSources()).containsEntry("origin", "stub");
        });
    }

    @Test
    void a_new_album_gets_the_tracks_a_source_lists_as_catalogue_tracks() {
        STUB.trackList = List.of(TrackFinding.titled(1, "Wired"), TrackFinding.titled(2, "Rock Palma"));

        var album = album("At the End of the Day", "Dervish");

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(getAlbum(album.id()).tracks()).extracting(TrackDTO::title).containsExactly("Wired", "Rock Palma"));
    }

    @Test
    void a_tune_created_by_hand_gets_its_empty_author_transcription_and_key() {
        STUB.tune = new TuneFinding(27, "Anon.", ABC, "Edorian");

        var id = createTune("Cooley's", "reel");

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var tune = client.get().uri("/api/tunes/{id}", id).exchange().expectStatus().isOk().expectBody(TuneDTO.class).returnResult().getResponseBody();
            assertThat(tune.author()).isEqualTo("Anon.");
            assertThat(tune.abc()).isEqualTo(ABC);
            assertThat(tune.key()).isEqualTo("Edorian");
        });
    }

    @Test
    void a_source_that_is_down_does_not_fail_the_creation() {
        STUB.unreachable.set(true);
        STUB2.unreachable.set(true);

        var album = album("Arc", "Dervish");

        await().atMost(Duration.ofSeconds(20)).until(() -> !starting(STUB, "tracklist").isEmpty());
        assertThat(getAlbum(album.id()).title()).isEqualTo("Arc");
        assertThat(artistOf(album).name()).isEqualTo("Dervish");
    }

    // --- enriched again when edited ------------------------------------------------------------------------------

    @Test
    void a_renamed_album_is_searched_again_by_its_new_title() {
        var album = album("Arc", "Dervish");
        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "tracklist Dervish/Arc").size() == 1);

        putAlbum(album.id(), Map.of("title", "Arc (2018)", "artist", "Dervish"));

        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "tracklist Dervish/Arc (2018)").size() == 1);
    }

    @Test
    void another_edit_of_an_artist_enriched_yesterday_asks_no_source() {
        var album = album("Arc", "Dervish");
        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "bio Dervish").size() == 1);
        settle();
        var before = STUB.calls.size() + STUB2.calls.size();

        putProfile(album.artistId(), Map.of("website", "https://dervish.example.org"));
        settle();

        assertThat(STUB.calls.size() + STUB2.calls.size()).isEqualTo(before);
    }

    @Test
    void an_artist_still_incomplete_a_week_after_its_last_attempt_is_searched_again_by_an_edit() {
        var album = album("Arc", "Dervish");
        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "bio Dervish").size() == 1);
        settle();
        db.sql("UPDATE enrichment_attempts SET attempted_at = now() - interval '8 days' WHERE kind = 'artist'").fetch().rowsUpdated().block();

        putProfile(album.artistId(), Map.of("website", "https://dervish.example.org"));

        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "bio Dervish").size() == 2);
    }

    // --- does not trigger itself -----------------------------------------------------------------------------------

    @Test
    void what_a_run_stores_starts_no_further_run() {
        STUB.artist = altan();
        STUB.trackList = List.of(TrackFinding.titled(1, "Wired"));
        STUB.album = new AlbumFinding(java.time.LocalDate.of(1992, 1, 1), null);

        var album = album("Harvest Storm", "Altan");
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(artistOf(album).origin()).isEqualTo("Donegal");
            assertThat(getAlbum(album.id()).tracks()).hasSize(1);
            assertThat(getAlbum(album.id()).releaseDate()).isNotNull();
        });
        settle();

        assertThat(starting(STUB, "tracklist")).hasSize(1);
        assertThat(starting(STUB, "artist Altan")).hasSize(1);
        assertThat(count("enrichment_attempts", null)).isEqualTo(2);
    }

    @Test
    void events_of_a_bulk_import_or_of_enrichment_start_nothing() {
        var created = trackService.execute(new FillAlbum(null, "Dervish", "Arc", null, null, "stub", Set.of())).block(Duration.ofSeconds(30));
        var tune = createTune("The Kesh", "jig");
        var dto = albumWithoutTracks(created.id());
        var artist = getArtist(created.artistId());
        settle();
        STUB.reset();
        STUB2.reset();

        for (var origin : List.of(Origin.IMPORT, Origin.ENRICHMENT)) {
            publish(new AlbumChanged(dto, origin));
            publish(new ArtistChanged(artist, origin));
            publish(new TuneChanged(tune, origin));
        }
        publish(new TuneChanged(null, Origin.ACCOUNT)); // a bulk import ended: nothing to look up
        settle();

        assertThat(STUB.calls).isEmpty();
        assertThat(STUB2.calls).isEmpty();
        assertThat(count("enrichment_attempts", null)).isEqualTo(1); // the Tune's own, made by an Account: nothing for the rest
    }

    @Test
    void a_manual_search_always_searches_whatever_was_attempted_before() {
        var album = album("Arc", "Dervish");
        await().atMost(Duration.ofSeconds(20)).until(() -> starting(STUB, "tracklist").size() == 1);
        settle();

        enrich("albums", album.id()).expectStatus().isOk();

        assertThat(starting(STUB, "tracklist")).hasSize(2);
    }

    @Test
    void a_folder_of_eleven_uploads_of_one_album_searches_the_album_and_the_artist_once() {
        for (var i = 1; i <= 11; i++) {
            upload(Map.of("title", "Track " + i, "description", "A reel", "artist", "Dervish", "album", "Arc"), KNEES_UP_MP3)
                    .expectStatus().isCreated();
        }
        await().atMost(Duration.ofSeconds(60)).until(() -> starting(STUB, "tracklist").size() >= 1 && starting(STUB, "bio").size() >= 1);
        settle();

        assertThat(starting(STUB, "tracklist")).hasSize(1);
        assertThat(starting(STUB, "bio")).hasSize(1);
        assertThat(count("track_albums", null)).isEqualTo(1);
    }

    @Test
    void eleven_events_for_one_album_search_it_once() {
        var created = trackService.execute(new FillAlbum(null, "Dervish", "Arc", null, null, "stub", Set.of())).block(Duration.ofSeconds(30));
        var dto = albumWithoutTracks(created.id());
        settle();
        STUB.reset();

        for (var i = 0; i < 11; i++) {
            publish(new AlbumChanged(dto, Origin.UPLOAD));
        }
        settle();

        assertThat(starting(STUB, "tracklist")).hasSize(1);
    }

    // --- Lookups run one at a time ---------------------------------------------------------------------------------

    @Test
    void several_albums_at_once_are_looked_up_one_after_the_other() {
        var albums = new java.util.ArrayList<AlbumDTO>();
        for (var i = 1; i <= 6; i++) {
            albums.add(trackService.execute(new FillAlbum(null, "Artist " + i, "Album " + i, null, null, "stub", Set.of())).block(Duration.ofSeconds(30)));
        }
        settle();
        STUB.reset();
        STUB2.reset();
        STUB.delay = Duration.ofMillis(100);
        STUB2.delay = Duration.ofMillis(100);

        albums.forEach(album -> publish(new AlbumChanged(albumWithoutTracks(album.id()), Origin.UPLOAD)));
        await().atMost(Duration.ofSeconds(60)).until(() -> starting(STUB, "tracklist").size() == 6);
        settle();

        assertThat(STUB.maxRunning.get()).isEqualTo(1);
        assertThat(STUB2.maxRunning.get()).isLessThanOrEqualTo(1);
    }
}
