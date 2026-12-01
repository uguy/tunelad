package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.TrackDTO;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** "Enrich a Track on request": the background enrichment of an upload runs again, answered 202. */
class TrackEnrichmentTest extends OnRequestTest {

    private TrackDTO upload() {
        return upload(Map.of("title", "Reels", "description", "A reel", "artist", "Dervish", "album", "Arc"), KNEES_UP_MP3)
                .expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    @Test
    void running_again_fills_what_a_source_now_has() {
        var track = upload();
        await().atMost(Duration.ofSeconds(30)).until(() -> count("event_publication", "completion_date IS NULL") == 0);
        assertThat(getAlbum(track.albumId()).releaseDate()).isNull();
        STUB.album = new AlbumFinding(LocalDate.of(2018, 3, 1), null);

        enrich("tracks", track.id()).expectStatus().isAccepted();

        await().atMost(Duration.ofSeconds(15)).until(() -> getAlbum(track.albumId()).releaseDate() != null);
        assertThat(getAlbum(track.albumId()).releaseDateSource()).isEqualTo("stub");
    }

    @Test
    void an_unknown_track_is_404_and_no_credentials_401() {
        var track = upload();

        enrich("tracks", "unknown").expectStatus().isNotFound();
        enrich("tracks", track.id(), null).expectStatus().isUnauthorized();
    }
}
