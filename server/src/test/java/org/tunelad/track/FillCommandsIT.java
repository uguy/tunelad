package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.ApplyTags;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The FillAlbum and ClassifyArtist commands of enrichment: the track spec's requirement "Found values only fill empty ones". */
class FillCommandsIT extends AbstractApiTest {

    @Autowired
    TrackService tracks;

    @Autowired
    ArtistService artistService;

    private AlbumDTO getAlbum(String id) {
        return client.get().uri("/api/albums/{id}", id).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private ArtistDTO getArtist(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    private void putJson(String uri, Object body, Object... vars) {
        client.put().uri(uri, vars).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isOk();
    }

    private FillAlbum album(String artist, String title, String cover, LocalDate date, String source, String... outranks) {
        return new FillAlbum(null, artist, title, cover, date, source, Set.of(outranks));
    }

    @Test
    void new_album_from_tags_alone() {
        var album = tracks.execute(album("Dervish", "Live in Palma", null, null, "thesession")).block();

        assertThat(album.title()).isEqualTo("Live in Palma");
        assertThat(album.artist()).isEqualTo("Dervish");
        assertThat(album.coverUrl()).isNull();
        assertThat(album.releaseDate()).isNull();
        assertThat(count("track_albums", null)).isEqualTo(1);
        assertThat(count("track_artists", null)).isEqualTo(1);
    }

    @Test
    void album_with_no_artist() {
        var album = tracks.execute(album(null, "Live in Palma", null, null, "thesession")).block();

        assertThat(album.artist()).isNull();
        assertThat(count("track_albums", null)).isEqualTo(1);
    }

    @Test
    void no_duplicate_album_ignoring_case_and_whitespace() {
        var first = tracks.execute(album("Dervish", "Live in Palma", null, null, "thesession")).block();
        var second = tracks.execute(album(" dervish ", "  live in palma ", "/c.jpg", null, "thesession")).block();

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(count("track_albums", null)).isEqualTo(1);
        assertThat(count("track_artists", null)).isEqualTo(1);
        assertThat(getAlbum(first.id()).coverUrl()).isEqualTo("/c.jpg");
    }

    @Test
    void found_values_fill_only_empty_ones() {
        var first = tracks.execute(album("Dervish", "Live in Palma", "/first.jpg", null, "thesession")).block();

        tracks.execute(album("Dervish", "Live in Palma", "/second.jpg", LocalDate.of(2001, 5, 1), "thesession")).block();

        var album = getAlbum(first.id());
        assertThat(album.coverUrl()).isEqualTo("/first.jpg");
        assertThat(album.releaseDate()).isEqualTo(LocalDate.of(2001, 5, 1));
    }

    @Test
    void declared_cover_is_kept() {
        var created = client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("title", "Live in Palma", "artist", "Dervish", "coverUrl", "https://example.org/mine.jpg"))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();

        tracks.execute(album("Dervish", "Live in Palma", "/found.jpg", LocalDate.of(2001, 5, 1), "thesession", "other")).block();

        var album = getAlbum(created.id());
        assertThat(album.coverUrl()).isEqualTo("https://example.org/mine.jpg");
        assertThat(album.coverSource()).isEqualTo("declared");
        assertThat(album.releaseDate()).isEqualTo(LocalDate.of(2001, 5, 1));
        assertThat(album.releaseDateSource()).isEqualTo("thesession");
    }

    @Test
    void value_found_by_a_lower_priority_source_is_replaced() {
        var first = tracks.execute(album("Dervish", "Live in Palma", "/low.jpg", null, "other")).block();

        tracks.execute(album("Dervish", "Live in Palma", "/high.jpg", null, "thesession")).block();
        assertThat(getAlbum(first.id()).coverUrl()).isEqualTo("/low.jpg");

        tracks.execute(album("Dervish", "Live in Palma", "/high.jpg", null, "thesession", "other")).block();
        var album = getAlbum(first.id());
        assertThat(album.coverUrl()).isEqualTo("/high.jpg");
        assertThat(album.coverSource()).isEqualTo("thesession");
    }

    @Test
    void fill_by_album_id() {
        var created = tracks.execute(album("Dervish", "Live in Palma", null, null, "thesession")).block();

        tracks.execute(new FillAlbum(created.id(), null, null, "/c.jpg", null, "thesession", Set.of())).block();

        assertThat(getAlbum(created.id()).coverUrl()).isEqualTo("/c.jpg");
        assertThat(tracks.execute(new FillAlbum("nope", null, null, "/c.jpg", null, "thesession", Set.of())).blockOptional()).isEmpty();
    }

    @Test
    void session_recording_gets_no_album() {
        var uploaded = uploadFile(Map.of("title", "A", "artist", "Dervish", "sessionRecording", "true"),
                named("a.mp3", org.tunelad.media.TestAudio.tagged("mp3", Map.of()))).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        tracks.execute(new ApplyTags(uploaded.id(), null, null, "Live in Palma", null)).block();

        assertThat(count("track_albums", null)).isZero();
        assertThat(client.get().uri("/api/tracks/{id}", uploaded.id()).exchange().expectBody(TrackDTO.class)
                .returnResult().getResponseBody().albumId()).isNull();
    }

    @Test
    void classify_creates_an_artist_with_kind_and_members() {
        var band = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Mairéad Ní Mhaonaigh", " paul brock "), "thesession", Set.of())).block();

        var artist = getArtist(band.id());
        assertThat(artist.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(artist.kindSource()).isEqualTo("thesession");
        assertThat(artist.members()).extracting(ArtistDTO.Ref::name).containsExactlyInAnyOrder("Mairéad Ní Mhaonaigh", "paul brock");
        var member = getArtist(artist.members().get(0).id());
        assertThat(member.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(member.kindSource()).isEqualTo("thesession");
        assertThat(count("track_band_members", "source = 'thesession'")).isEqualTo(2);
    }

    @Test
    void classify_matches_the_name_ignoring_case() {
        var first = artistService.execute(new ClassifyArtist("Altan", null, null, "thesession", Set.of())).block();
        var second = artistService.execute(new ClassifyArtist(" altan ", ArtistKind.BAND, null, "thesession", Set.of())).block();

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(count("track_artists", null)).isEqualTo(1);
        assertThat(second.kind()).isEqualTo(ArtistKind.BAND);
    }

    @Test
    void declared_kind_kept() {
        var artist = artistService.execute(new ClassifyArtist("Altan", null, null, "thesession", Set.of())).block();
        putJson("/api/artists/{id}", Map.of("kind", "musician"), artist.id());

        var result = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Paul Brock"), "thesession", Set.of("other", "thesession"))).block();

        assertThat(result.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(result.kindSource()).isEqualTo("declared");
        assertThat(result.members()).isEmpty();
    }

    @Test
    void declared_members_kept() {
        var band = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, null, "thesession", Set.of())).block();
        putJson("/api/artists/{id}/members", Map.of("members", List.of("Paul Brock")), band.id());

        var result = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Someone Else"), "thesession", Set.of("thesession"))).block();

        assertThat(result.members()).extracting(ArtistDTO.Ref::name).containsExactly("Paul Brock");
    }

    @Test
    void found_members_are_not_replaced_by_the_same_source() {
        var band = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Paul Brock"), "thesession", Set.of())).block();

        var result = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Someone Else"), "thesession", Set.of())).block();

        assertThat(result.id()).isEqualTo(band.id());
        assertThat(result.members()).extracting(ArtistDTO.Ref::name).containsExactly("Paul Brock");
    }

    @Test
    void found_band_never_lists_a_band_or_itself_as_member() {
        artistService.execute(new ClassifyArtist("Other Band", ArtistKind.BAND, null, "thesession", Set.of())).block();

        var result = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Altan", "other band", "Paul Brock"), "thesession", Set.of())).block();

        assertThat(result.members()).extracting(ArtistDTO.Ref::name).containsExactly("Paul Brock");
    }
}
