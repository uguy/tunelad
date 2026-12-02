package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.tunelad.AbstractApiTest;
import org.tunelad.media.TestAudio;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The track spec's Session recording and Album hint requirements: one test per scenario. */
@TestPropertySource(properties = "tunelad.test.stub.ffprobe=false")
class AlbumHintTest extends AbstractApiTest {

    /** Uploads a file whose tags are these, with these parts (and no Set); the tags are read after the response. */
    private TrackDTO uploadTagged(String name, Map<String, String> tags, Map<String, String> extraParts) {
        var parts = new HashMap<String, String>(extraParts);
        parts.put("setId", null);
        return uploadFile(parts, named(name, TestAudio.tagged("mp3", tags))).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    private TrackDTO getTrack(String id) {
        return client.get().uri("/api/tracks/{id}", id).exchange().expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    /** Waits for the tags to be applied: the title they give replaces the file name. */
    private TrackDTO tagged(TrackDTO uploaded, String title) {
        await().atMost(Duration.ofSeconds(20)).until(() -> title.equals(getTrack(uploaded.id()).title()));
        return getTrack(uploaded.id());
    }

    @Test
    void declared_session_recording() {
        var uploaded = uploadTagged("a.mp3", Map.of("title", "A"), Map.of("sessionRecording", "true"));

        assertThat(uploaded.sessionRecording()).isTrue();
        assertThat(getTrack(uploaded.id()).sessionRecording()).isTrue();
        assertThat(count("track_tracks", "session_recording")).isEqualTo(1);
    }

    @Test
    void session_recording_not_declared() {
        var uploaded = uploadTagged("a.mp3", Map.of("title", "A"), Map.of());

        var track = tagged(uploaded, "A");
        assertThat(track.sessionRecording()).isFalse();
        assertThat(track.album()).isNull();
        assertThat(track.albumId()).isNull();
        assertThat(listTracks()).extracting(TrackDTO::sessionRecording).containsOnly(false);
    }

    @Test
    void tags_lack_an_album() {
        var hint = Map.of("albumHint", "Live at Doolin", "artist", "The Boys");
        var first = uploadTagged("one.mp3", Map.of("title", "One"), hint);
        // Same folder, spelt with other case and surrounding space
        var second = uploadTagged("two.mp3", Map.of("title", "Two"),
                Map.of("albumHint", "  live at doolin ", "artist", "the boys"));

        var one = tagged(first, "One");
        var two = tagged(second, "Two");

        await().atMost(Duration.ofSeconds(20)).until(() -> getTrack(first.id()).album() != null && getTrack(second.id()).album() != null);
        one = getTrack(first.id());
        two = getTrack(second.id());
        assertThat(one.album()).isEqualTo("Live at Doolin");
        assertThat(two.album()).isEqualTo("Live at Doolin");
        assertThat(one.albumId()).isNotNull().isEqualTo(two.albumId());
        assertThat(count("track_albums", null)).isEqualTo(1);
        assertThat(one.sessionRecording()).isFalse();
    }

    @Test
    void tags_win() {
        var uploaded = uploadTagged("one.mp3", Map.of("title", "One", "album", "Hills of Clare"),
                Map.of("albumHint", "Live at Doolin", "artist", "The Boys"));

        var track = tagged(uploaded, "One");

        assertThat(track.album()).isEqualTo("Hills of Clare");
        assertThat(count("track_albums", "title = 'Live at Doolin'")).isZero();
    }

    @Test
    void declared_album_wins() {
        var uploaded = uploadTagged("one.mp3", Map.of("title", "One"),
                Map.of("albumHint", "Live at Doolin", "album", "Mine", "artist", "The Boys"));

        var track = tagged(uploaded, "One");

        assertThat(track.album()).isEqualTo("Mine");
        assertThat(count("track_albums", "title = 'Live at Doolin'")).isZero();
    }

    @Test
    void session_recording_ignores_the_hint() {
        var uploaded = uploadTagged("one.mp3", Map.of("title", "One"),
                Map.of("albumHint", "Live at Doolin", "sessionRecording", "true", "artist", "The Boys"));

        var track = tagged(uploaded, "One");

        assertThat(track.album()).isNull();
        assertThat(track.albumId()).isNull();
        assertThat(track.sessionRecording()).isTrue();
        assertThat(count("track_albums", null)).isZero();
    }

    @Test
    void a_hint_without_an_artist_makes_an_album_with_no_artist() {
        var uploaded = uploadTagged("one.mp3", Map.of("title", "One"), Map.of("albumHint", "Live at Doolin"));

        tagged(uploaded, "One");

        await().atMost(Duration.ofSeconds(20)).until(() -> getTrack(uploaded.id()).albumId() != null);
        assertThat(getTrack(uploaded.id()).album()).isEqualTo("Live at Doolin");
        assertThat(count("track_albums", "artist_id IS NULL")).isEqualTo(1);
    }
}
