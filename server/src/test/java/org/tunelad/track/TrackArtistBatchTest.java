package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's "Set the Artist of several Tracks". */
class TrackArtistBatchTest extends AlbumTestSupport {

    private WebTestClient.ResponseSpec patch(Object ids, Object artist, String token) {
        var body = new java.util.HashMap<String, Object>();
        body.put("trackIds", ids);
        body.put("artist", artist);
        return send(HttpMethod.PATCH, "/api/tracks", body, token);
    }

    @Test
    void set_the_artist() {
        var a = alices("A", null, null);
        var b = alices("B", null, null);
        var c = alices("C", null, null);
        var other = alices("Other", null, null);

        patch(List.of(a.id(), b.id(), c.id()), "Dervish", UPLOADER_TOKEN).expectStatus().isNoContent();

        for (var track : List.of(a, b, c)) {
            assertThat(getTrack(track.id()).artist()).isEqualTo("Dervish");
        }
        assertThat(getTrack(other.id()).artist()).isNull();
        assertThat(count("track_artists", "name = 'Dervish'")).isEqualTo(1);
    }

    @Test
    void the_name_resolves_like_any_artist_name() {
        var existing = alices("Existing", "Dervish", null);
        var a = alices("A", null, null);

        patch(List.of(a.id()), "  dervish ", UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(count("track_artists", null)).isEqualTo(1);
        assertThat(getTrack(a.id()).artist()).isEqualTo("Dervish");
        assertThat(getTrack(existing.id()).artist()).isEqualTo("Dervish");
    }

    @Test
    void a_track_of_someone_else() {
        var mine = alices("Mine", null, null);
        var bobs = upload("Bobs", null, null, BOB_TOKEN);

        patch(List.of(mine.id(), bobs.id()), "Dervish", UPLOADER_TOKEN).expectStatus().isForbidden();

        // None of the Tracks changed, and the Artist was not even created
        assertThat(getTrack(mine.id()).artist()).isNull();
        assertThat(getTrack(bobs.id()).artist()).isNull();
        assertThat(count("track_artists", "name = 'Dervish'")).isZero();
    }

    @Test
    void refusals() {
        var mine = alices("Mine", null, null);

        patch(List.of(mine.id()), "Dervish", null).expectStatus().isUnauthorized();
        patch(List.of(mine.id()), "  ", UPLOADER_TOKEN).expectStatus().isBadRequest();
        patch(List.of(mine.id()), null, UPLOADER_TOKEN).expectStatus().isBadRequest();
        patch(List.of(mine.id(), "none"), "Dervish", UPLOADER_TOKEN).expectStatus().isNotFound();
        patch(List.of(" "), "Dervish", UPLOADER_TOKEN).expectStatus().isBadRequest();
        patch(null, "Dervish", UPLOADER_TOKEN).expectStatus().isBadRequest();
        assertThat(getTrack(mine.id()).artist()).isNull();
    }

}
