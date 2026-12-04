package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's "Provenance of Album and Artist values" and "Found values only fill empty ones". */
class ProvenanceIT extends AbstractApiTest {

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

    private String setKind(String id, String kind) {
        client.put().uri("/api/artists/{id}", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("kind", kind)).exchange().expectStatus().isOk();
        return id;
    }

    @Test
    void found_cover_is_marked_with_its_source() {
        var found = tracks.execute(new FillAlbum(null, "Dervish", "Live in Palma", "/api/albums/x/cover",
                LocalDate.of(2001, 5, 1), "thesession", Set.of())).block();

        var album = getAlbum(found.id());
        assertThat(album.coverUrl()).isEqualTo("/api/albums/x/cover");
        assertThat(album.coverSource()).isEqualTo("thesession");
        assertThat(album.releaseDateSource()).isEqualTo("thesession");
    }

    @Test
    void album_without_values_has_no_provenance() {
        var found = tracks.execute(new FillAlbum(null, "Dervish", "Live in Palma", null, null, "thesession", Set.of())).block();

        var album = getAlbum(found.id());
        assertThat(album.coverSource()).isNull();
        assertThat(album.releaseDateSource()).isNull();
    }

    @Test
    void album_created_by_hand_is_declared() {
        var created = client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("title", "At the End of the Day", "artist", "Dervish", "coverUrl", "https://example.org/c.jpg",
                        "releaseDate", "1996-05-01"))
                .exchange().expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();

        assertThat(created.coverSource()).isEqualTo("declared");
        assertThat(created.releaseDateSource()).isEqualTo("declared");
        assertThat(getAlbum(created.id()).coverSource()).isEqualTo("declared");
    }

    @Test
    void edit_makes_a_found_kind_declared() {
        var found = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of(), "thesession", Set.of())).block();
        assertThat(getArtist(found.id()).kindSource()).isEqualTo("thesession");

        setKind(found.id(), "band");

        assertThat(getArtist(found.id()).kindSource()).isEqualTo("declared");
    }

    @Test
    void edit_to_another_kind_is_declared() {
        var found = artistService.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of(), "thesession", Set.of())).block();

        setKind(found.id(), "musician");

        var artist = getArtist(found.id());
        assertThat(artist.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(artist.kindSource()).isEqualTo("declared");
    }

    @Test
    void unclassified_artist_has_no_kind_provenance() {
        var found = artistService.execute(new ClassifyArtist("Altan", null, List.of(), "thesession", Set.of())).block();

        assertThat(getArtist(found.id()).kindSource()).isNull();
    }

    @Test
    void existing_rows_are_declared() {
        db.sql("INSERT INTO track_artists (id, name, kind) VALUES ('old', 'Old Band', 'band')").then().block();
        db.sql("INSERT INTO track_albums (id, version, title, cover_url) VALUES ('oldalbum', 1, 'Old', 'https://example.org/c.jpg')").then().block();

        assertThat(getArtist("old").kindSource()).isEqualTo("declared");
        assertThat(getAlbum("oldalbum").coverSource()).isEqualTo("declared");
    }
}
