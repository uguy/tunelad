package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTrack.Listed;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for "List the Tracks of a Tune" of openspec/changes/tune-page-tracks-where-heard: one test per spec scenario. */
class TuneTracksIT extends AbstractApiTest {

    @Autowired
    TrackService tracks;

    private TrackDTO catalogueTrack(String albumId, String title, int position, Listed... listed) {
        return tracks.execute(new AddCatalogueTrack(albumId, title, position, List.of(listed), accountOf(UPLOADER_TOKEN)))
                .block(Duration.ofSeconds(30));
    }

    private AlbumDTO createAlbum(String title, String artist) {
        return client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue(Map.of("title", title, "artist", artist))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private TrackDTO uploadSet(String title, String performances, String... tuneIds) {
        var parts = new HashMap<String, String>();
        parts.put("title", title);
        parts.put("description", "A track");
        parts.put("setId", createSet(tuneIds).id());
        if (performances != null) parts.put("performances", performances);
        return upload(parts, KNEES_UP_MP3).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    private TuneTrackPage tracksOf(String tuneId, String query) {
        return client.get().uri("/api/tunes/" + tuneId + "/tracks" + query).exchange().expectStatus().isOk()
                .expectBody(TuneTrackPage.class).returnResult().getResponseBody();
    }

    @Test
    void tracks_across_the_catalogue() {
        var kesh = createTune("The Kesh", "jig");
        var cooleys = createTune("Cooley's", "reel");
        var album = createAlbum("At the End of the Day", "Dervish");
        var first = uploadSet("Zebra", "[{\"startOffsetSeconds\": 95.5}]", kesh);
        var second = catalogueTrack(album.id(), "Apple", 1, new Listed("The Kesh", kesh));
        uploadSet("Other", null, cooleys);

        var page = tracksOf(kesh, "");

        assertThat(page.nextCursor()).isNull();
        assertThat(page.items()).extracting(TuneTrackDTO::id).containsExactly(second.id(), first.id());
        var uploaded = page.items().get(1);
        assertThat(uploaded.title()).isEqualTo("Zebra");
        assertThat(uploaded.startOffsetSeconds()).isEqualTo(95.5);
        assertThat(uploaded.artist()).isEqualTo(first.artist());
        assertThat(uploaded.album()).isNull();
        assertThat(uploaded.catalogue()).isFalse();
    }

    @Test
    void a_catalogue_track() {
        var kesh = createTune("The Kesh", "jig");
        var album = createAlbum("At the End of the Day", "Dervish");
        var track = catalogueTrack(album.id(), "Kesh set", 1, new Listed("The Kesh", kesh));

        var item = tracksOf(kesh, "").items().get(0);

        assertThat(item.id()).isEqualTo(track.id());
        assertThat(item.catalogue()).isTrue();
        assertThat(item.album()).isEqualTo("At the End of the Day");
        assertThat(item.albumId()).isEqualTo(album.id());
        assertThat(item.artist()).isEqualTo("Dervish");
        assertThat(item.artistId()).isNotNull();
    }

    @Test
    void unresolved_performances_do_not_count() {
        var kesh = createTune("The Kesh", "jig");
        var album = createAlbum("At the End of the Day", "Dervish");
        catalogueTrack(album.id(), "Unresolved", 1, new Listed("The Kesh", null));

        assertThat(tracksOf(kesh, "").items()).isEmpty();
    }

    @Test
    void same_tune_twice_in_a_track() {
        var kesh = createTune("The Kesh", "jig");
        var cooleys = createTune("Cooley's", "reel");
        var track = uploadSet("Twice", "[{\"startOffsetSeconds\": 10}, {\"startOffsetSeconds\": 20}, {\"startOffsetSeconds\": 30}]",
                kesh, cooleys, kesh);

        var items = tracksOf(kesh, "").items();

        assertThat(items).extracting(TuneTrackDTO::id).containsExactly(track.id());
        assertThat(items.get(0).startOffsetSeconds()).isEqualTo(10.0);
    }

    @Test
    void paging() {
        var kesh = createTune("The Kesh", "jig");
        var album = createAlbum("At the End of the Day", "Dervish");
        var expected = new ArrayList<String>();
        for (int i = 1; i <= 120; i++) {
            expected.add(catalogueTrack(album.id(), "Track %03d".formatted(i), i, new Listed("The Kesh", kesh)).id());
        }

        var seen = new ArrayList<String>();
        var pages = 0;
        String after = null;
        do {
            var page = tracksOf(kesh, "?limit=50" + (after == null ? "" : "&after=" + after));
            page.items().forEach(item -> seen.add(item.id()));
            after = page.nextCursor();
            pages++;
        } while (after != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void tune_never_recorded_and_anonymous_access() {
        var kesh = createTune("The Kesh", "jig");

        var page = tracksOf(kesh, "");

        assertThat(page.items()).isEmpty();
        assertThat(page.nextCursor()).isNull();
        assertThat(tracksOf("unknown", "").items()).isEmpty();
    }

    @Test
    void track_counts_of_several_tunes_and_sets() {
        var kesh = createTune("The Kesh", "jig");
        var cooleys = createTune("Cooley's", "reel");
        var unused = createTune("Unused", "reel");
        var album = createAlbum("At the End of the Day", "Dervish");
        var first = uploadSet("One", null, kesh, cooleys, kesh);
        uploadSet("Two", null, kesh);
        catalogueTrack(album.id(), "Catalogue", 1, new Listed("The Kesh", kesh));
        catalogueTrack(album.id(), "Unresolved", 2, new Listed("The Kesh", null));

        var tuneCounts = client.get().uri("/api/tunes/track-counts?id=" + kesh + "&id=" + cooleys + "&id=" + unused + "&id=unknown")
                .exchange().expectStatus().isOk()
                .expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Long>>() {}).returnResult().getResponseBody();
        assertThat(tuneCounts).containsOnly(Map.entry(kesh, 3L), Map.entry(cooleys, 1L), Map.entry(unused, 0L), Map.entry("unknown", 0L));
        assertThat(tuneCounts.get(kesh)).isEqualTo(tracksOf(kesh, "").items().size());

        var recorded = first.set();
        var setCounts = client.get().uri("/api/sets/track-counts?id=" + recorded.id() + "&id=nope")
                .exchange().expectStatus().isOk()
                .expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Long>>() {}).returnResult().getResponseBody();
        assertThat(setCounts).containsOnly(Map.entry(recorded.id(), 1L), Map.entry("nope", 0L));

        client.get().uri("/api/tunes/track-counts").exchange().expectStatus().isOk().expectBody().json("{}");
        client.get().uri("/api/sets/track-counts").exchange().expectStatus().isOk().expectBody().json("{}");
        // the literal path wins over /api/tunes/{id}: it is not read as the id "track-counts"
        client.get().uri("/api/tunes/track-counts?id=" + kesh).exchange().expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(org.springframework.http.MediaType.APPLICATION_JSON)
                .expectBody().jsonPath("$['" + kesh + "']").isEqualTo(3);
    }

    @Test
    void track_counts_accept_at_most_100_ids() {
        var many = new StringBuilder();
        for (int i = 0; i < 101; i++) many.append(i == 0 ? "?" : "&").append("id=x").append(i);
        client.get().uri("/api/tunes/track-counts" + many).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/sets/track-counts" + many).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/tunes/track-counts" + many.substring(0, many.lastIndexOf("&"))).exchange().expectStatus().isOk();
    }
}
