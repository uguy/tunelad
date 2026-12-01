package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.media.CoverStore;

import java.time.Duration;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's "An Artist has a photo" and the media spec's "Serve an Artist's photo". */
class ArtistPhotoTest extends AbstractApiTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired
    CoverStore covers;

    private String artist(String name) {
        upload(Map.of("title", "Track by " + name, "description", "A reel", "artist", name), KNEES_UP_MP3).expectStatus().isCreated();
        return db.sql("SELECT id FROM track_artists WHERE lower(name) = lower(:n)").bind("n", name)
                .map(row -> row.get("id", String.class)).one().block();
    }

    private WebTestClient.ResponseSpec putPhoto(String id, byte[] body, String declaredType, String token) {
        return client.put().uri("/api/artists/{id}/photo", id).headers(h -> {
            if (token != null) h.setBearerAuth(token);
        }).contentType(MediaType.parseMediaType(declaredType)).bodyValue(body).exchange();
    }

    private ArtistDTO get(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    private static byte[] withSize(byte[] header, int size) {
        var bytes = new byte[size];
        System.arraycopy(header, 0, bytes, 0, header.length);
        return bytes;
    }

    // --- An Artist has a photo -------------------------------------------------------------------

    @Test
    void upload_a_photo() {
        var id = artist("Altan");

        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();

        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk()
                .expectHeader().contentType(MediaType.IMAGE_PNG).expectBody(byte[].class).isEqualTo(PNG);
        var stored = get(id);
        assertThat(stored.photoUrl()).isEqualTo("/api/artists/" + id + "/photo");
        assertThat(stored.detailSources()).containsEntry("photo", "declared");
    }

    @Test
    void the_type_comes_from_the_bytes_not_from_the_declared_type() {
        var id = artist("Altan");
        var jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
        var webp = new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

        putPhoto(id, jpeg, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectHeader().contentType(MediaType.IMAGE_JPEG);

        putPhoto(id, webp, "application/octet-stream", UPLOADER_TOKEN).expectStatus().isNoContent();
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectHeader().contentType("image/webp");
    }

    @Test
    void a_real_jpeg() throws Exception {
        var id = artist("Altan");
        var image = new ClassPathResource("mp3/Frenzy_of_the_Meeting.jpg").getContentAsByteArray();

        putPhoto(id, image, "image/jpeg", UPLOADER_TOKEN).expectStatus().isNoContent();

        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(image);
    }

    @Test
    void not_an_image() {
        var id = artist("Altan");
        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();

        putPhoto(id, "this is text".getBytes(), "image/jpeg", UPLOADER_TOKEN).expectStatus().isBadRequest();
        putPhoto(id, new byte[0], "image/png", UPLOADER_TOKEN).expectStatus().isBadRequest();
        // GIF is an image, but not one of the three types
        putPhoto(id, "GIF89a......".getBytes(), "image/gif", UPLOADER_TOKEN).expectStatus().isBadRequest();

        // The photo is unchanged
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(PNG);
    }

    @Test
    void too_large() {
        var id = artist("Altan");

        putPhoto(id, withSize(PNG, 3 * 1024 * 1024), "image/png", UPLOADER_TOKEN).expectStatus().isEqualTo(413);

        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isNotFound();
        assertThat(get(id).photoUrl()).isNull();
    }

    @Test
    void a_photo_of_the_largest_size_is_accepted() {
        var id = artist("Altan");

        putPhoto(id, withSize(PNG, 2 * 1024 * 1024), "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();
    }

    @Test
    void unknown_artist() {
        putPhoto("no-such-artist", PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNotFound();
        client.delete().uri("/api/artists/no-such-artist/photo").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .exchange().expectStatus().isNotFound();
    }

    @Test
    void unauthenticated() {
        var id = artist("Altan");

        putPhoto(id, PNG, "image/png", null).expectStatus().isUnauthorized();
        client.delete().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isUnauthorized();

        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isNotFound();
    }

    @Test
    void no_photo() {
        var id = artist("Altan");

        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isNotFound();
        var stored = get(id);
        assertThat(stored.photoUrl()).isNull();
        assertThat(stored.detailSources()).doesNotContainKey("photo");
    }

    // --- Serve an Artist's photo -----------------------------------------------------------------

    @Test
    void photo_served_with_nosniff_and_a_cache_validator() {
        var id = artist("Altan");
        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();

        var etag = client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk()
                .expectHeader().contentType(MediaType.IMAGE_PNG)
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectHeader().exists("ETag")
                .returnResult(byte[].class).getResponseHeaders().getETag();

        client.get().uri("/api/artists/{id}/photo", id).header("If-None-Match", etag).exchange().expectStatus().isNotModified();
    }

    @Test
    void replaced_photo() {
        var id = artist("Altan");
        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();
        var first = client.get().uri("/api/artists/{id}/photo", id).exchange().returnResult(byte[].class).getResponseHeaders().getETag();
        var jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3};

        putPhoto(id, jpeg, "image/jpeg", UPLOADER_TOKEN).expectStatus().isNoContent();

        var second = client.get().uri("/api/artists/{id}/photo", id).header("If-None-Match", first).exchange()
                .expectStatus().isOk().expectHeader().contentType(MediaType.IMAGE_JPEG)
                .expectBody(byte[].class).isEqualTo(jpeg);
    }

    @Test
    void photo_goes_with_the_artists_record_only() {
        var id = artist("Altan");
        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();
        assertThat(covers.find("artist/" + id).block(Duration.ofSeconds(10))).isNotNull();

        client.delete().uri("/api/artists/{id}/photo", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .exchange().expectStatus().isNoContent();

        assertThat(covers.find("artist/" + id).block(Duration.ofSeconds(10))).isNull();
        assertThat(count("media_covers", null)).isZero();
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isNotFound();
        assertThat(get(id).photoUrl()).isNull();
        // Nothing to remove the second time
        client.delete().uri("/api/artists/{id}/photo", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .exchange().expectStatus().isNoContent();
    }

    @Test
    void a_photo_never_answers_for_an_album() {
        var id = artist("Altan");
        putPhoto(id, PNG, "image/png", UPLOADER_TOKEN).expectStatus().isNoContent();

        // The Album route has its own key space: the Artist's id is not an Album's
        client.get().uri("/api/albums/{id}/cover", id).exchange().expectStatus().isNotFound();
        assertThat(Arrays.equals(covers.find("artist/" + id).block().image(), PNG)).isTrue();
    }
}
