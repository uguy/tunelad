package org.tunelad.track;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The scenarios of "Tracks carry their date added and duration" of openspec/changes/archive/2026-12-03-redesign-lists-albums-artists-player. */
@org.springframework.test.context.TestPropertySource(properties = "tunelad.test.stub.ffmpeg=false")
class TrackDurationIT extends AlbumTestSupport {

    /** Sets the length the audio of the Track is known to have, as its waveform does once built; null as before. */
    private void setDuration(String trackId, Integer seconds) {
        var spec = db.sql("UPDATE media_waveforms SET duration_seconds = :seconds WHERE file_key = :key").bind("key", trackId);
        (seconds == null ? spec.bindNull("seconds", Integer.class) : spec.bind("seconds", seconds)).then().block(Duration.ofSeconds(30));
    }

    /** Waits for the waveform of the Track's audio, so that nothing computes it after the test set its duration. */
    private void awaitWaveform(String trackId) {
        await().atMost(Duration.ofSeconds(30)).until(() -> count("media_waveforms", "file_key = '" + trackId + "' AND status = 'READY'") == 1);
    }

    @Test
    void date_added() {
        var before = Instant.now().minusSeconds(5);
        var track = alices("Knees Up", "Breabach", null);
        var album = album("Frenzy", "Breabach");
        var catalogue = catalogue(album.id(), "Listed", 1);

        assertThat(track.createdAt()).isAfter(before).isBeforeOrEqualTo(Instant.now());
        assertThat(getTrack(track.id()).createdAt()).isEqualTo(track.createdAt());
        assertThat(getTrack(catalogue.id()).createdAt()).isNotNull();
        assertThat(catalogue.createdAt()).isNotNull();
        var page = client.get().uri("/api/tracks?limit=100").exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
        assertThat(page.items()).isNotEmpty().allMatch(listed -> listed.createdAt() != null);
    }

    @Test
    void duration_of_audio_is_measured_when_the_waveform_is_built() {
        var track = alices("Knees Up", "Breabach", null);

        await().atMost(Duration.ofSeconds(30)).until(() -> getTrack(track.id()).durationSeconds() != null);

        assertThat(getTrack(track.id()).durationSeconds()).isPositive();
    }

    @Test
    void duration_of_audio() {
        var track = alices("Knees Up", "Breabach", null);
        awaitWaveform(track.id());
        setDuration(track.id(), 252);

        assertThat(getTrack(track.id()).durationSeconds()).isEqualTo(252);
        var page = client.get().uri("/api/tracks?limit=100").exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
        assertThat(page.items()).filteredOn(listed -> listed.id().equals(track.id())).extracting(TrackDTO::durationSeconds).containsExactly(252);
    }

    @Test
    void no_duration_yet() {
        var album = album("Frenzy", "Breabach");
        var catalogue = catalogue(album.id(), "Listed", 1);
        var track = alices("Knees Up", "Breabach", null);
        awaitWaveform(track.id());
        setDuration(track.id(), null);

        assertThat(getTrack(catalogue.id()).durationSeconds()).isNull();
        assertThat(getTrack(track.id()).durationSeconds()).isNull();
    }

    @Test
    void album_duration() {
        var first = alices("First", "Breabach", "Frenzy");
        var second = alices("Second", "Breabach", "Frenzy");
        awaitWaveform(first.id());
        awaitWaveform(second.id());
        setDuration(first.id(), 252);
        setDuration(second.id(), 120);
        var albumId = first.albumId();
        catalogue(albumId, "Not played yet", 3);

        assertThat(getAlbum(albumId).durationSeconds()).isEqualTo(372);
        var listed = client.get().uri("/api/albums?limit=100").exchange().expectStatus().isOk()
                .expectBody(AlbumPage.class).returnResult().getResponseBody();
        assertThat(listed.items()).filteredOn(album -> album.id().equals(albumId)).extracting(AlbumDTO::durationSeconds).containsExactly(372);

        setDuration(first.id(), null);
        setDuration(second.id(), null);
        assertThat(getAlbum(albumId).durationSeconds()).isNull();
    }

    @Test
    void an_album_of_catalogue_tracks_has_no_duration() {
        var album = album("Frenzy", "Breabach");
        catalogue(album.id(), "Listed", 1);

        assertThat(getAlbum(album.id()).durationSeconds()).isNull();
    }
}
