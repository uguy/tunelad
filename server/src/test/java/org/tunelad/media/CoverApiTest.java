package org.tunelad.media;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for the media spec's "Album covers are served by the app". */
class CoverApiTest extends AbstractApiTest {

    @Autowired
    CoverStore covers;

    @Test
    void serve_a_stored_cover() throws Exception {
        var image = new ClassPathResource("mp3/Frenzy_of_the_Meeting.jpg").getContentAsByteArray();
        covers.store("album-1", image, "image/jpeg").block(Duration.ofSeconds(10));

        // Anonymous, like the album it belongs to
        client.get().uri("/api/albums/album-1/cover").exchange()
                .expectStatus().isOk()
                .expectHeader().contentType(MediaType.IMAGE_JPEG)
                .expectBody(byte[].class).isEqualTo(image);
    }

    @Test
    void a_new_cover_replaces_the_old_one() {
        covers.store("album-1", new byte[]{1}, "image/png").block(Duration.ofSeconds(10));
        covers.store("album-1", new byte[]{2, 3}, "image/webp").block(Duration.ofSeconds(10));

        client.get().uri("/api/albums/album-1/cover").exchange()
                .expectStatus().isOk()
                .expectHeader().contentType("image/webp")
                .expectBody(byte[].class).isEqualTo(new byte[]{2, 3});
    }

    @Test
    void no_cover() {
        client.get().uri("/api/albums/unknown/cover").exchange().expectStatus().isNotFound();
    }

    @Test
    void a_deleted_cover_is_gone() {
        covers.store("album-1", new byte[]{1}, "image/png").block(Duration.ofSeconds(10));
        covers.delete("album-1").block(Duration.ofSeconds(10));

        client.get().uri("/api/albums/album-1/cover").exchange().expectStatus().isNotFound();
    }
}
