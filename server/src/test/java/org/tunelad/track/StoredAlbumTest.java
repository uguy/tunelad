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

/** The track spec's "A Track's Artist and Album title are stored as best effort": one test per scenario. */
@TestPropertySource(properties = "tunelad.test.stub.ffprobe=false")
class StoredAlbumTest extends AbstractApiTest {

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

    private AlbumDTO getAlbum(String id) {
        return client.get().uri("/api/albums/{id}", id).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private TrackDTO awaitAlbum(TrackDTO uploaded) {
        await().atMost(Duration.ofSeconds(20)).until(() -> getTrack(uploaded.id()).albumId() != null);
        return getTrack(uploaded.id());
    }

    @Test
    void declared_artist_and_album_at_upload() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "artist", "Dervish", "album", "Live in Palma"));

        assertThat(uploaded.albumId()).isNotNull();
        var album = getAlbum(uploaded.albumId());
        assertThat(album.title()).isEqualTo("Live in Palma");
        assertThat(album.artist()).isEqualTo("Dervish");
        assertThat(album.tracks()).extracting(TrackDTO::id).containsExactly(uploaded.id());
        assertThat(count("track_artists", null)).isEqualTo(1);
    }

    @Test
    void album_read_from_the_tags() {
        var tags = Map.of("title", "One", "artist", "Dervish", "album", "Live in Palma");
        var first = uploadTagged("one.mp3", tags, Map.of());
        var second = uploadTagged("two.mp3", Map.of("title", "Two", "artist", " dervish ", "album", " live in palma"), Map.of());

        var one = awaitAlbum(first);
        var two = awaitAlbum(second);

        assertThat(one.albumId()).isEqualTo(two.albumId());
        assertThat(count("track_albums", null)).isEqualTo(1);
        assertThat(getAlbum(one.albumId()).tracks()).extracting(TrackDTO::id).containsExactlyInAnyOrder(first.id(), second.id());
    }

    @Test
    void album_with_no_artist() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "album", "Live in Palma"));

        assertThat(uploaded.albumId()).isNotNull();
        var album = getAlbum(uploaded.albumId());
        assertThat(album.title()).isEqualTo("Live in Palma");
        assertThat(album.artist()).isNull();
        assertThat(album.artistId()).isNull();
        assertThat(album.tracks()).extracting(TrackDTO::id).containsExactly(uploaded.id());
        // Listing and fetching an Album with no Artist works
        client.get().uri("/api/albums").exchange().expectStatus().isOk();
    }

    @Test
    void the_same_title_with_no_artist_is_one_album() {
        var first = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "album", "Live in Palma"));
        var second = uploadTagged("b.mp3", Map.of(), Map.of("title", "B", "album", "  LIVE in palma "));

        assertThat(second.albumId()).isEqualTo(first.albumId());
        assertThat(count("track_albums", null)).isEqualTo(1);
    }

    @Test
    void artist_given_later() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "album", "Live in Palma"));
        var artistless = uploaded.albumId();

        edit(uploaded.id(), Map.of("title", "A", "album", "Live in Palma", "artist", "Dervish"), UPLOADER_TOKEN)
                .expectStatus().isOk();

        var track = getTrack(uploaded.id());
        assertThat(track.albumId()).isNotNull().isNotEqualTo(artistless);
        var album = getAlbum(track.albumId());
        assertThat(album.title()).isEqualTo("Live in Palma");
        assertThat(album.artist()).isEqualTo("Dervish");
        assertThat(getAlbum(artistless).tracks()).isEmpty();
    }

    @Test
    void artist_without_album() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "artist", "Dervish"));

        assertThat(uploaded.albumId()).isNull();
        assertThat(count("track_artists", null)).isEqualTo(1);
        assertThat(count("track_albums", null)).isZero();
    }

    @Test
    void album_title_changed_in_an_edit() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "artist", "Dervish", "album", "Live in Palma"));
        var former = uploaded.albumId();

        edit(uploaded.id(), Map.of("title", "A", "album", "Harmony Hill", "artist", "Dervish"), UPLOADER_TOKEN)
                .expectStatus().isOk();

        var track = getTrack(uploaded.id());
        assertThat(track.albumId()).isNotNull().isNotEqualTo(former);
        var album = getAlbum(track.albumId());
        assertThat(album.title()).isEqualTo("Harmony Hill");
        assertThat(album.artist()).isEqualTo("Dervish");
        assertThat(getAlbum(former).tracks()).isEmpty();
    }

    @Test
    void clearing_the_title_unlinks_without_deleting_the_album() {
        var uploaded = uploadTagged("a.mp3", Map.of(), Map.of("title", "A", "artist", "Dervish", "album", "Live in Palma"));

        edit(uploaded.id(), Map.of("title", "A", "artist", "Dervish"), UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(getTrack(uploaded.id()).albumId()).isNull();
        assertThat(count("track_albums", null)).isEqualTo(1);
    }

    @Test
    void session_recording() {
        var uploaded = uploadTagged("a.mp3", Map.of(),
                Map.of("title", "A", "artist", "Dervish", "album", "Live in Palma", "sessionRecording", "true"));

        assertThat(uploaded.albumId()).isNull();
        assertThat(count("track_albums", null)).isZero();
    }

    @Test
    void a_hint_makes_an_album_with_no_artist() {
        var uploaded = uploadTagged("one.mp3", Map.of("title", "One"), Map.of("albumHint", "Live at Doolin"));

        var track = awaitAlbum(uploaded);

        assertThat(track.album()).isEqualTo("Live at Doolin");
        assertThat(getAlbum(track.albumId()).artist()).isNull();
    }
}
