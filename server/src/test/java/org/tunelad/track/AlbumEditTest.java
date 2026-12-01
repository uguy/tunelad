package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.tunelad.media.CoverStore;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The track spec's "Edit an Album", "An Album has a cover", "Delete an Album" and "Albums cover grid counts". */
class AlbumEditTest extends AlbumTestSupport {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired
    CoverStore covers;

    private org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec editAlbum(String id, Map<String, ?> body, String token) {
        return send(HttpMethod.PUT, "/api/albums/{id}", body, token, id);
    }

    private static byte[] jpeg(int size) {
        var bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        return bytes;
    }

    private org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec putCover(String id, byte[] body, String declared, String token) {
        return client.put().uri("/api/albums/{id}/cover", id).headers(h -> {
            if (token != null) h.setBearerAuth(token);
        }).contentType(MediaType.parseMediaType(declared)).bodyValue(body).exchange();
    }

    // --- Edit an Album ---------------------------------------------------------------------------

    @Test
    void edit_the_title() {
        var arc = album("Arc", "Michael McGoldrick");
        var track = alices("Five and Drive", "Michael McGoldrick", "Arc");
        var live = follow();

        editAlbum(arc.id(), Map.of("title", "Arc (2018)", "artist", "Michael McGoldrick"), UPLOADER_TOKEN).expectStatus().isOk()
                .expectBody(AlbumDTO.class).value(body -> assertThat(body.title()).isEqualTo("Arc (2018)"));

        assertThat(getAlbum(arc.id()).title()).isEqualTo("Arc (2018)");
        // The Tracks say the new title too, and the Album is announced
        assertThat(getTrack(track.id()).album()).isEqualTo("Arc (2018)");
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", arc.id()) > 0);
    }

    @Test
    void change_the_artist_and_the_date() {
        var arc = album("Arc", "Michael McGoldrick");

        var body = new HashMap<String, Object>(Map.of("title", "Arc", "artist", "Lúnasa", "releaseDate", "2018-09-14"));
        var edited = editAlbum(arc.id(), body, UPLOADER_TOKEN).expectStatus().isOk().expectBody(AlbumDTO.class).returnResult().getResponseBody();

        assertThat(edited.artist()).isEqualTo("Lúnasa");
        assertThat(edited.releaseDate()).hasToString("2018-09-14");
        assertThat(edited.releaseDateSource()).isEqualTo("declared");
        // Omitting the date clears it
        var cleared = editAlbum(arc.id(), Map.of("title", "Arc", "artist", "Lúnasa"), UPLOADER_TOKEN).expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
        assertThat(cleared.releaseDate()).isNull();
        assertThat(cleared.releaseDateSource()).isNull();
    }

    @Test
    void description() {
        var arc = album("Arc", "Michael McGoldrick");

        editAlbum(arc.id(), Map.of("title", "Arc", "artist", "Michael McGoldrick", "description", "Recorded live in Dublin"), UPLOADER_TOKEN)
                .expectStatus().isOk();
        var stored = getAlbum(arc.id());
        assertThat(stored.description()).isEqualTo("Recorded live in Dublin");
        assertThat(stored.detailSources()).containsEntry("description", "declared");

        editAlbum(arc.id(), Map.of("title", "Arc", "artist", "Michael McGoldrick"), UPLOADER_TOKEN).expectStatus().isOk();
        assertThat(getAlbum(arc.id()).description()).isNull();
        assertThat(getAlbum(arc.id()).detailSources()).doesNotContainKey("description");
    }

    @Test
    void a_found_description_stays_found_until_it_changes() {
        var arc = album("Arc", "Michael McGoldrick");
        db.sql("UPDATE track_albums SET description = 'From the net', description_source = 'wikipedia' WHERE id = :id").bind("id", arc.id()).then().block();

        editAlbum(arc.id(), Map.of("title", "Arc 2", "artist", "Michael McGoldrick", "description", "From the net"), UPLOADER_TOKEN).expectStatus().isOk();
        assertThat(getAlbum(arc.id()).detailSources()).containsEntry("description", "wikipedia");

        editAlbum(arc.id(), Map.of("title", "Arc 2", "artist", "Michael McGoldrick", "description", "Mine"), UPLOADER_TOKEN).expectStatus().isOk();
        assertThat(getAlbum(arc.id()).detailSources()).containsEntry("description", "declared");
    }

    @Test
    void name_taken() {
        album("Arc", "Michael McGoldrick");
        var wired = album("Wired", "Michael McGoldrick");

        editAlbum(wired.id(), Map.of("title", "arc ", "artist", "michael mcgoldrick"), UPLOADER_TOKEN).expectStatus().isEqualTo(409);

        var unchanged = getAlbum(wired.id());
        assertThat(unchanged.title()).isEqualTo("Wired");
        assertThat(unchanged.artist()).isEqualTo("Michael McGoldrick");
    }

    @Test
    void the_same_name_may_be_kept_or_taken_by_another_artist() {
        var arc = album("Arc", "Michael McGoldrick");
        album("Arc", "Lúnasa");

        editAlbum(arc.id(), Map.of("title", "ARC", "artist", "Michael McGoldrick", "description", "x"), UPLOADER_TOKEN).expectStatus().isOk();
        editAlbum(arc.id(), Map.of("title", "Arc", "artist", "Dervish"), UPLOADER_TOKEN).expectStatus().isOk();
    }

    @Test
    void refusals() {
        var arc = album("Arc", "Michael McGoldrick");

        editAlbum(arc.id(), Map.of("title", "  ", "artist", "Michael McGoldrick"), UPLOADER_TOKEN).expectStatus().isBadRequest();
        editAlbum(arc.id(), Map.of("title", "Arc", "artist", " "), UPLOADER_TOKEN).expectStatus().isBadRequest();
        editAlbum(arc.id(), Map.of("artist", "Michael McGoldrick"), UPLOADER_TOKEN).expectStatus().isBadRequest();
        editAlbum("none", Map.of("title", "Arc", "artist", "Michael McGoldrick"), UPLOADER_TOKEN).expectStatus().isNotFound();
        editAlbum(arc.id(), Map.of("title", "Other", "artist", "Michael McGoldrick"), null).expectStatus().isUnauthorized();
        assertThat(getAlbum(arc.id()).title()).isEqualTo("Arc");
    }

    // --- An Album has a cover --------------------------------------------------------------------

    @Test
    void upload_a_cover() {
        var arc = album("Arc", "Michael McGoldrick");
        var image = jpeg(300 * 1024);
        var live = follow();

        putCover(arc.id(), image, "image/jpeg", UPLOADER_TOKEN).expectStatus().isNoContent();

        var stored = getAlbum(arc.id());
        assertThat(stored.coverUrl()).isEqualTo("/api/albums/" + arc.id() + "/cover");
        assertThat(stored.coverSource()).isEqualTo("declared");
        client.get().uri("/api/albums/{id}/cover", arc.id()).exchange().expectStatus().isOk()
                .expectHeader().contentType(MediaType.IMAGE_JPEG).expectBody(byte[].class).isEqualTo(image);
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", arc.id()) > 0);
    }

    @Test
    void the_type_comes_from_the_bytes() {
        var arc = album("Arc", "Michael McGoldrick");

        putCover(arc.id(), PNG, "image/jpeg", UPLOADER_TOKEN).expectStatus().isNoContent();

        client.get().uri("/api/albums/{id}/cover", arc.id()).exchange().expectHeader().contentType(MediaType.IMAGE_PNG);
    }

    @Test
    void not_an_image() {
        var arc = album("Arc", "Michael McGoldrick");
        putCover(arc.id(), jpeg(1000), "image/jpeg", UPLOADER_TOKEN).expectStatus().isNoContent();

        putCover(arc.id(), "just text".getBytes(), "image/jpeg", UPLOADER_TOKEN).expectStatus().isBadRequest();

        // The cover is unchanged
        client.get().uri("/api/albums/{id}/cover", arc.id()).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(jpeg(1000));
    }

    @Test
    void too_large() {
        var arc = album("Arc", "Michael McGoldrick");

        putCover(arc.id(), jpeg(3 * 1024 * 1024), "image/jpeg", UPLOADER_TOKEN).expectStatus().isEqualTo(413);

        assertThat(getAlbum(arc.id()).coverUrl()).isNull();
    }

    @Test
    void cover_refusals() {
        var arc = album("Arc", "Michael McGoldrick");

        putCover(arc.id(), PNG, "image/png", null).expectStatus().isUnauthorized();
        putCover("none", PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNotFound();
        send(HttpMethod.DELETE, "/api/albums/{id}/cover", null, null, arc.id()).expectStatus().isUnauthorized();
        send(HttpMethod.DELETE, "/api/albums/{id}/cover", null, UPLOADER_TOKEN, "none").expectStatus().isNotFound();
        assertThat(getAlbum(arc.id()).coverUrl()).isNull();
    }

    @Test
    void remove_a_found_cover() {
        var arc = album("Arc", "Michael McGoldrick");
        covers.store(arc.id(), PNG, "image/png").block(Duration.ofSeconds(30));
        db.sql("UPDATE track_albums SET cover_url = :url, cover_source = 'thesession' WHERE id = :id")
                .bind("url", "/api/albums/" + arc.id() + "/cover").bind("id", arc.id()).then().block();
        assertThat(getAlbum(arc.id()).coverSource()).isEqualTo("thesession");

        send(HttpMethod.DELETE, "/api/albums/{id}/cover", null, UPLOADER_TOKEN, arc.id()).expectStatus().isNoContent();

        var stored = getAlbum(arc.id());
        assertThat(stored.coverUrl()).isNull();
        assertThat(stored.coverSource()).isNull();
        client.get().uri("/api/albums/{id}/cover", arc.id()).exchange().expectStatus().isNotFound();
        assertThat(covers.find(arc.id()).block(Duration.ofSeconds(30))).isNull();
    }

    // --- Delete an Album -------------------------------------------------------------------------

    @Test
    void delete() {
        var arc = album("Arc", "Michael McGoldrick");
        var audio = alices("Five and Drive", "Michael McGoldrick", "Arc");
        var placeholder = catalogue(arc.id(), "Frankie Goes to Town", 2);
        putCover(arc.id(), PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();
        // The Album is searchable once announced
        await().atMost(Duration.ofSeconds(15)).until(() -> count("search_albums", "id = '" + arc.id() + "'") == 1);

        send(HttpMethod.DELETE, "/api/albums/{id}", null, UPLOADER_TOKEN, arc.id()).expectStatus().isNoContent();

        client.get().uri("/api/albums/{id}", arc.id()).exchange().expectStatus().isNotFound();
        var remaining = getTrack(audio.id());
        assertThat(remaining.albumId()).isNull();
        assertThat(remaining.albumPosition()).isNull();
        assertThat(remaining.album()).isNull();
        client.get().uri("/api/tracks/{id}", placeholder.id()).exchange().expectStatus().isNotFound();
        assertThat(covers.find(arc.id()).block(Duration.ofSeconds(30))).isNull();
        await().atMost(Duration.ofSeconds(15)).until(() -> count("search_albums", "id = '" + arc.id() + "'") == 0);
        await().atMost(Duration.ofSeconds(15)).until(() -> count("search_tracks", "id = '" + placeholder.id() + "'") == 0);
    }

    @Test
    void delete_refusals() {
        var arc = album("Arc", "Michael McGoldrick");

        send(HttpMethod.DELETE, "/api/albums/{id}", null, null, arc.id()).expectStatus().isUnauthorized();
        send(HttpMethod.DELETE, "/api/albums/{id}", null, UPLOADER_TOKEN, "none").expectStatus().isNotFound();
        getAlbum(arc.id());
    }

    // --- The counts of the cover grid ------------------------------------------------------------

    @Test
    void the_counts() {
        var arc = album("Arc", "Michael McGoldrick");
        var empty = album("Wired", "Michael McGoldrick");
        alices("One", "Michael McGoldrick", "Arc");
        catalogue(arc.id(), "Two", 2);
        catalogue(arc.id(), "Three", 3);

        var page = client.get().uri("/api/albums").exchange().expectStatus().isOk().expectBody(AlbumPage.class).returnResult().getResponseBody();

        var byId = page.items().stream().collect(java.util.stream.Collectors.toMap(AlbumDTO::id, a -> a));
        assertThat(byId.get(arc.id()).trackCount()).isEqualTo(3);
        assertThat(byId.get(arc.id()).playableTrackCount()).isEqualTo(1);
        assertThat(byId.get(arc.id()).tracks()).isEmpty();
        assertThat(byId.get(empty.id()).trackCount()).isZero();
        assertThat(byId.get(empty.id()).playableTrackCount()).isZero();
        var single = getAlbum(arc.id());
        assertThat(single.trackCount()).isEqualTo(3);
        assertThat(single.playableTrackCount()).isEqualTo(1);
        // The Albums of an Artist carry them too
        var artistId = db.sql("SELECT id FROM track_artists WHERE name = 'Michael McGoldrick'").map(r -> r.get("id", String.class)).one().block();
        var ofArtist = client.get().uri("/api/artists/{id}/albums", artistId).exchange().expectBodyList(AlbumDTO.class).returnResult().getResponseBody();
        assertThat(ofArtist).filteredOn(a -> a.id().equals(arc.id())).extracting(AlbumDTO::trackCount, AlbumDTO::playableTrackCount).containsExactly(org.assertj.core.groups.Tuple.tuple(3L, 1L));
    }
}
