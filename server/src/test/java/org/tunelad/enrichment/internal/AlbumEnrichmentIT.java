package org.tunelad.enrichment.internal;

import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.tunelad.TestTokens;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.PerformanceDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.tune.DanceType;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * "Enrich an Album on request" and what it stores: a found track list as Catalogue Tracks, the Tunes of a found track,
 * the release date and cover, and the instruments irishtune.info gives the Album's musicians, through the whole
 * application with stub sources.
 */
class AlbumEnrichmentIT extends OnRequestIT {

    private static TrackFinding titled(int position, String title) {
        return TrackFinding.titled(position, title);
    }

    private JsonNode summary(String albumId) {
        return enrich("albums", albumId).expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    // --- Enrich an Album on request ------------------------------------------------------------------------------

    @Test
    void an_empty_album_gets_the_tracks_a_source_lists() {
        var album = album("At the End of the Day", "Dervish");
        STUB.trackList = List.of(titled(1, "Wired"), titled(2, "Rock Palma"), titled(3, "Cooley's"));

        var summary = summary(album.id());

        assertThat(summary.path("tracksFound").asInt()).isEqualTo(3);
        assertThat(summary.path("tracksAdded").asInt()).isEqualTo(3);
        var stored = getAlbum(album.id()).tracks();
        assertThat(stored).extracting(TrackDTO::title).containsExactly("Wired", "Rock Palma", "Cooley's");
        assertThat(stored).extracting(TrackDTO::albumPosition).containsExactly(1, 2, 3);
        assertThat(stored).allMatch(track -> Boolean.TRUE.equals(track.catalogue()));
        assertThat(summary.path("sources")).extracting(JsonNode::asText).containsExactly("stub1");
    }

    @Test
    void an_album_with_no_artist_is_a_conflict_and_no_source_is_asked() {
        var album = trackService.execute(new FillAlbum(null, null, "Nameless", null, null, "stub1", Set.of())).block();
        STUB.trackList = List.of(titled(1, "Wired"));

        enrich("albums", album.id()).expectStatus().isEqualTo(409);

        assertThat(STUB.calls).isEmpty();
        assertThat(STUB2.calls).isEmpty();
    }

    @Test
    void nothing_found_changes_nothing() {
        var album = album("Arc", "Dervish");

        var summary = summary(album.id());

        assertThat(summary.path("tracksFound").asInt()).isZero();
        assertThat(summary.path("tracksAdded").asInt()).isZero();
        assertThat(summary.path("tunesAdded").asInt()).isZero();
        assertThat(summary.path("filled")).isEmpty();
        assertThat(summary.path("unreachable")).isEmpty();
        assertThat(getAlbum(album.id()).tracks()).isEmpty();
    }

    @Test
    void a_source_that_is_down_is_reported_and_the_next_one_is_used() {
        var album = album("Arc", "Dervish");
        STUB.unreachable.set(true);
        STUB2.trackList = List.of(titled(1, "Wired"), titled(2, "Rock Palma"));

        var summary = summary(album.id());

        assertThat(summary.path("unreachable")).extracting(JsonNode::asText).contains("stub1").doesNotContain("stub2");
        assertThat(summary.path("tracksAdded").asInt()).isEqualTo(2);
        assertThat(getAlbum(album.id()).tracks()).extracting(TrackDTO::title).containsExactly("Wired", "Rock Palma");
    }

    @Test
    void sources_still_running_at_the_deadline_count_as_unreachable_and_what_was_found_is_kept() {
        var album = album("Arc", "Dervish");
        STUB.trackList = List.of(titled(1, "Wired"));
        STUB.delay = Duration.ofSeconds(6);

        var summary = summary(album.id());

        assertThat(summary.path("unreachable")).extracting(JsonNode::asText).contains("stub1");
        assertThat(summary.path("tracksAdded").asInt()).isZero();
    }

    @Test
    void a_second_request_while_one_runs_is_a_conflict() {
        var album = album("Arc", "Dervish");
        STUB.trackList = List.of(titled(1, "Wired"));
        STUB.delay = Duration.ofSeconds(1);

        var first = reactor.core.publisher.Mono.fromRunnable(() -> enrich("albums", album.id()).expectStatus().isOk())
                .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()).toFuture();
        await().pollDelay(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> true);

        enrich("albums", album.id(), TestTokens.bearer("bob", "Bob Smith")).expectStatus().isEqualTo(409);

        await().atMost(Duration.ofSeconds(10)).until(first::isDone);
        assertThat(getAlbum(album.id()).tracks()).hasSize(1);
        // The guard is released: the album can be searched again
        enrich("albums", album.id()).expectStatus().isOk();
    }

    @Test
    void without_credentials_the_answer_is_401_and_an_unknown_album_is_404() {
        var album = album("Arc", "Dervish");

        enrich("albums", album.id(), null).expectStatus().isUnauthorized();
        enrich("albums", "unknown").expectStatus().isNotFound();
        assertThat(STUB.calls).isEmpty();
    }

    // --- A found track list becomes Catalogue Tracks -------------------------------------------------------------

    @Test
    void missing_tracks_are_added_and_tracks_with_audio_are_unchanged() {
        var album = album("Arc", "Dervish");
        var wired = upload("Wired", "Dervish", "Arc");
        STUB.trackList = List.of(titled(1, "Wired"), titled(2, "Two"), titled(3, "Three"));
        await().atMost(Duration.ofSeconds(30)).until(() -> count("event_publication", "completion_date IS NULL") == 0);

        var summary = summary(album.id());

        assertThat(summary.path("tracksFound").asInt()).isEqualTo(3);
        assertThat(summary.path("tracksAdded").asInt()).isEqualTo(2);
        var stored = getAlbum(album.id()).tracks();
        assertThat(stored).extracting(TrackDTO::title).containsExactlyInAnyOrder("Wired", "Two", "Three");
        var unchanged = stored.stream().filter(track -> track.id().equals(wired.id())).findFirst().orElseThrow();
        assertThat(unchanged.catalogue()).isFalse();
        assertThat(unchanged.title()).isEqualTo("Wired");
        assertThat(unchanged.performances()).hasSameSizeAs(wired.performances());
    }

    @Test
    void running_again_adds_nothing() {
        var album = album("Arc", "Dervish");
        STUB.trackList = List.of(titled(1, "Wired"), titled(2, "Two"));
        assertThat(summary(album.id()).path("tracksAdded").asInt()).isEqualTo(2);

        var again = summary(album.id());

        assertThat(again.path("tracksFound").asInt()).isEqualTo(2);
        assertThat(again.path("tracksAdded").asInt()).isZero();
        assertThat(getAlbum(album.id()).tracks()).hasSize(2);
    }

    @Test
    void the_same_title_at_another_position_is_not_added() {
        var album = album("Arc", "Dervish");
        client.post().uri("/api/albums/{id}/tracks", album.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("trackIds", List.of(upload("First", "Dervish", "Arc").id(), upload("Wassalou River", "Dervish", "Arc").id())))
                .exchange().expectStatus().isNoContent();
        STUB.trackList = List.of(titled(1, "First"), titled(3, "Wassalou River"));

        assertThat(summary(album.id()).path("tracksAdded").asInt()).isZero();
    }

    @Test
    void a_track_listed_with_tunes_and_one_unknown_tune_has_no_set() {
        var album = album("Arc", "Dervish");
        STUB.trackList = List.of(
                TrackFinding.ofTunes(1, List.of(new TrackFinding.Tune("Cooley's", DanceType.REEL, 27), new TrackFinding.Tune("The Kesh", DanceType.JIG, 28))),
                TrackFinding.ofTunes(2, List.of(new TrackFinding.Tune("Cooley's", DanceType.REEL, 27), new TrackFinding.Tune("Mystery", DanceType.REEL, null))));

        var summary = summary(album.id());

        assertThat(summary.path("tunesAdded").asInt()).isEqualTo(4);
        var tracks = getAlbum(album.id()).tracks();
        var first = tracks.get(0);
        assertThat(first.title()).isEqualTo("Cooley's / The Kesh");
        assertThat(first.performances()).extracting(PerformanceDTO::tuneName).containsExactly("Cooley's", "The Kesh");
        assertThat(first.performances()).allMatch(performance -> performance.tuneId() != null);
        assertThat(first.set()).isNotNull();
        var second = tracks.get(1);
        assertThat(second.performances()).extracting(PerformanceDTO::listedName).containsExactly("Cooley's", "Mystery");
        assertThat(second.performances().get(0).tuneId()).isNotNull();
        assertThat(second.performances().get(1).tuneId()).isNull();
        assertThat(second.set()).isNull();
    }

    @Test
    void a_tune_without_a_thesession_id_is_matched_by_name_and_dance_type() {
        var album = album("Arc", "Dervish");
        var cooleys = createTune("Cooley's", "reel");
        STUB.trackList = List.of(TrackFinding.ofTunes(1, List.of(new TrackFinding.Tune("cooley's", DanceType.REEL, null))));

        summary(album.id());

        assertThat(getAlbum(album.id()).tracks().get(0).performances()).extracting(PerformanceDTO::tuneId).containsExactly(cooleys);
    }

    // --- The Tunes of a found track ----------------------------------------------------------------------------------

    @Test
    void a_catalogue_track_already_there_with_no_tunes_gets_the_tunes_for_its_place_and_keeps_its_title() {
        var album = album("Arc", "Dervish");
        var empty = trackService.execute(new org.tunelad.track.command.AddCatalogueTrack(album.id(), "Second", 2, List.of(), accountOf(UPLOADER_TOKEN))).block();
        STUB.tunesByPlace = Map.of(2, List.of(new TuneFinding(27, null, null), new TuneFinding(28, null, null)));

        var summary = summary(album.id());

        assertThat(summary.path("tunesAdded").asInt()).isEqualTo(2);
        var stored = client.get().uri("/api/tracks/{id}", empty.id()).exchange().expectBody(TrackDTO.class).returnResult().getResponseBody();
        assertThat(stored.title()).isEqualTo("Second");
        assertThat(stored.performances()).extracting(PerformanceDTO::tuneName).containsExactly("Cooley's", "The Kesh");
        assertThat(stored.set()).isNotNull();
    }

    @Test
    void a_track_with_audio_and_one_with_performances_are_not_given_tunes() {
        var album = album("Arc", "Dervish");
        var audio = upload("With audio", "Dervish", "Arc");
        var listed = trackService.execute(new org.tunelad.track.command.AddCatalogueTrack(album.id(), "Listed", 5,
                List.of(new org.tunelad.track.command.AddCatalogueTrack.Listed("Mystery", null)), accountOf(UPLOADER_TOKEN))).block();
        STUB.tunesByPlace = Map.of(1, List.of(new TuneFinding(27, null, null)), 5, List.of(new TuneFinding(27, null, null)));
        await().atMost(Duration.ofSeconds(30)).until(() -> count("event_publication", "completion_date IS NULL") == 0);

        summary(album.id());

        var stored = client.get().uri("/api/tracks/{id}", audio.id()).exchange().expectBody(TrackDTO.class).returnResult().getResponseBody();
        assertThat(stored.performances()).hasSameSizeAs(audio.performances());
        var kept = client.get().uri("/api/tracks/{id}", listed.id()).exchange().expectBody(TrackDTO.class).returnResult().getResponseBody();
        assertThat(kept.performances()).extracting(PerformanceDTO::listedName).containsExactly("Mystery");
        assertThat(STUB.calls).noneMatch(call -> call.startsWith("tunes 5") || call.startsWith("tunes 1"));
    }

    // --- Release date and cover on request ---------------------------------------------------------------------------

    @Test
    void the_empty_release_date_and_cover_are_filled_with_their_source() {
        var album = album("Arc", "Dervish");
        STUB.album = new AlbumFinding(LocalDate.of(2018, 3, 1), image("arc"));

        var summary = summary(album.id());

        assertThat(summary.path("filled")).extracting(JsonNode::asText).containsExactlyInAnyOrder("releaseDate", "cover");
        var stored = getAlbum(album.id());
        assertThat(stored.releaseDate()).isEqualTo(LocalDate.of(2018, 3, 1));
        assertThat(stored.releaseDateSource()).isEqualTo("stub1");
        assertThat(stored.coverSource()).isEqualTo("stub1");
        assertThat(stored.coverUrl()).isEqualTo("/api/albums/" + album.id() + "/cover");
        client.get().uri("/api/albums/{id}/cover", album.id()).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(PNG);
    }

    @Test
    void a_declared_cover_is_kept_and_not_listed() {
        var album = album("Arc", "Dervish");
        client.put().uri("/api/albums/{id}/cover", album.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.IMAGE_PNG)
                .bodyValue(PNG).exchange().expectStatus().isNoContent();
        STUB.album = new AlbumFinding(LocalDate.of(2018, 3, 1), image("other"));

        var summary = summary(album.id());

        assertThat(summary.path("filled")).extracting(JsonNode::asText).containsExactly("releaseDate");
        assertThat(getAlbum(album.id()).coverSource()).isEqualTo("declared");
    }

    @Test
    void one_album_changed_is_announced_after_the_run() {
        var stream = follow();
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(3)).until(() -> true);
        // Creating the Album announces it too; wait for that one so it is not mistaken for the run's
        var album = album("Arc", "Dervish");
        await().atMost(Duration.ofSeconds(10)).until(() -> announced(stream, "album.changed", album.id()) >= 1);
        STUB.album = new AlbumFinding(LocalDate.of(2018, 3, 1), image("arc"));
        STUB.trackList = List.of(titled(1, "One"), titled(2, "Two"), titled(3, "Three"));
        var created = announced(stream, "album.changed", album.id());

        summary(album.id());

        await().atMost(Duration.ofSeconds(10)).until(() -> announced(stream, "album.changed", album.id()) > created);
        await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> true);
        assertThat(announced(stream, "album.changed", album.id())).isEqualTo(created + 1);
    }

    // --- irishtune.info gives the instruments of an Album's musicians -----------------------------------------------

    @Test
    void the_instruments_beside_the_albums_artist_and_members_fill_only_their_empty_ones() {
        var album = album("Arc", "Michael McGoldrick");
        STUB.instruments = Map.of("Michael  McGoldrick", List.of("flute", "uilleann pipes"), "Guest Musician", List.of("banjo"));

        summary(album.id());

        var artist = getArtist(album.artistId());
        assertThat(artist.instruments()).containsExactly("flute", "uilleann pipes");
        assertThat(artist.detailSources()).containsEntry("instruments", "stub1");
        assertThat(count("track_artists", null)).isEqualTo(1);
    }

    @Test
    void a_member_of_the_albums_band_gets_its_instruments_and_declared_ones_are_kept() {
        var album = album("Arc", "Altan");
        client.put().uri("/api/artists/{id}", album.artistId()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("kind", "band")).exchange().expectStatus().isOk();
        var members = client.put().uri("/api/artists/{id}/members", album.artistId()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("members", List.of(Map.of("name", "Paul Brock"), Map.of("name", "Ciaran Tourish")))).exchange().expectStatus().isOk()
                .expectBody(org.tunelad.track.ArtistDTO.class).returnResult().getResponseBody().members();
        var tourish = members.stream().filter(member -> member.name().equals("Ciaran Tourish")).findFirst().orElseThrow();
        client.put().uri("/api/artists/{id}/profile", tourish.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("instruments", List.of("fiddle"))).exchange().expectStatus().isOk();
        STUB.instruments = Map.of("paul brock", List.of("accordion"), "Ciaran Tourish", List.of("banjo"), "Stranger", List.of("harp"));

        summary(album.id());

        var brock = members.stream().filter(member -> member.name().equals("Paul Brock")).findFirst().orElseThrow();
        assertThat(getArtist(brock.id()).instruments()).containsExactly("accordion");
        assertThat(getArtist(tourish.id()).instruments()).containsExactly("fiddle");
        assertThat(getArtist(tourish.id()).detailSources()).containsEntry("instruments", "declared");
        assertThat(count("track_artists", null)).isEqualTo(3);
    }

    private TrackDTO upload(String title, String artist, String album) {
        return uploadOk3(title, artist, album);
    }

    private TrackDTO uploadOk3(String title, String artist, String album) {
        return upload(Map.of("title", title, "description", "A reel", "artist", artist, "album", album), KNEES_UP_MP3)
                .expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
    }
}
