package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.AddCatalogueTrack;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's "Duplicate audio is detected on upload": one test per scenario, plus the attach endpoint. */
class DuplicateAudioTest extends AbstractApiTest {

    @org.springframework.beans.factory.annotation.Autowired
    TrackService tracks;

    /** Parts that leave {@code allowDuplicate} out, as a client that knows nothing of it does. */
    private static Map<String, String> plain(String title) {
        var parts = new HashMap<String, String>();
        parts.put("allowDuplicate", null);
        parts.put("title", title);
        return parts;
    }

    private static String bodyOf(WebTestClient.ResponseSpec response) {
        return new String(response.expectBody().returnResult().getResponseBody(), StandardCharsets.UTF_8);
    }

    @Test
    void same_audio_uploaded_twice() {
        var first = upload(plain("reel.mp3"), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
        var tracksBefore = count("track_tracks", null);

        var refused = upload(plain("again"), KNEES_UP_MP3).expectStatus().isEqualTo(409);

        assertThat(bodyOf(refused)).contains(first.id());
        assertThat(count("track_tracks", null)).isEqualTo(tracksBefore);
        assertThat(listTracks()).extracting(TrackDTO::title).doesNotContain("again");
    }

    @Test
    void nothing_is_left_behind_by_a_refused_duplicate() {
        upload(plain("first"), KNEES_UP_MP3).expectStatus().isCreated();
        var filesBefore = count("media_files", null);
        var chunksBefore = count("media_chunks", null);

        upload(plain("second"), KNEES_UP_MP3).expectStatus().isEqualTo(409);

        assertThat(count("media_files", "file_key NOT IN (SELECT id FROM track_tracks)")).isZero();
        assertThat(count("media_files", null)).isEqualTo(filesBefore);
        assertThat(count("media_chunks", null)).isEqualTo(chunksBefore);
        assertThat(count("track_performances", null)).isEqualTo(1);
    }

    @Test
    void duplicate_confirmed() {
        var first = upload(plain("first"), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
        var parts = plain("second");
        parts.put("allowDuplicate", "true");

        var second = upload(parts, KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(count("track_tracks", null)).isEqualTo(2);
        assertThat(count("track_tracks", "content_hash IS NOT NULL")).isEqualTo(2);
        assertThat(count("track_tracks", "content_hash = (SELECT content_hash FROM track_tracks WHERE id = '" + first.id() + "')")).isEqualTo(2);
    }

    @Test
    void different_audio() {
        upload(plain("first"), KNEES_UP_MP3).expectStatus().isCreated();

        upload(plain("other"), MOSSY_BANKS_MP3).expectStatus().isCreated();

        assertThat(count("track_tracks", null)).isEqualTo(2);
        assertThat(count("track_tracks", "content_hash IS NOT NULL")).isEqualTo(2);
    }

    @Test
    void the_hash_is_the_sha256_of_the_file() throws Exception {
        var bytes = new ClassPathResource(KNEES_UP_MP3).getInputStream().readAllBytes();
        var expected = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));

        var stored = upload(plain("first"), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(count("track_tracks", "id = '" + stored.id() + "' AND content_hash = '" + expected + "'")).isEqualTo(1);
    }

    @Test
    void attaching_audio_that_is_stored_already() {
        var first = upload(plain("first"), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
        var album = client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", "Album", "artist", "Dervish"))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
        var catalogue = tracks.execute(new AddCatalogueTrack(album.id(), "Cooley's", 1, List.of(), accountOf(UPLOADER_TOKEN)))
                .block(Duration.ofSeconds(30));

        var refused = attach(catalogue.id(), null).expectStatus().isEqualTo(409);

        assertThat(bodyOf(refused)).contains(first.id());
        assertThat(count("media_files", "file_key = '" + catalogue.id() + "'")).isZero();
        assertThat(count("track_tracks", "id = '" + catalogue.id() + "' AND catalogue")).isEqualTo(1);

        attach(catalogue.id(), "true").expectStatus().isOk();
        assertThat(count("media_files", "file_key = '" + catalogue.id() + "'")).isEqualTo(1);
    }

    private WebTestClient.ResponseSpec attach(String id, String allowDuplicate) {
        var builder = new MultipartBodyBuilder();
        if (allowDuplicate != null) builder.part("allowDuplicate", allowDuplicate);
        builder.part("file", new ClassPathResource(KNEES_UP_MP3));
        return client.post().uri("/api/tracks/{id}/audio", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build())).exchange();
    }
}
