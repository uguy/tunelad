package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestStubHttpServer;
import org.tunelad.media.TestAudio;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;

import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The Wikipedia source end to end, through the whole application: an upload by Dervish on "Live in Palma" gets its
 * Band, members, release date and a cover served by the app, all with {@code wikipedia} as their source, from a local
 * server answering like the MediaWiki API.
 */
class EnrichmentWikipediaEndToEndIT extends AbstractApiTest {

    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4};

    @Autowired
    TestStubHttpServer stubHttpServer;

    @BeforeEach
    void enableWikipediaStub() {
        stubHttpServer.enableWikipedia();
    }

    @Test
    void an_upload_gets_its_band_album_date_and_cover_from_wikipedia() {
        var parts = new HashMap<String, String>(Map.of("title", "Reels", "artist", "Dervish", "album", "Live in Palma"));
        parts.put("setId", null);
        var uploaded = uploadFile(parts, named("a.mp3", TestAudio.tagged("mp3", Map.of()))).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        await().atMost(Duration.ofSeconds(20)).until(() -> album(uploaded.albumId()).coverUrl() != null);

        var album = album(uploaded.albumId());
        assertThat(album.releaseDate()).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(album.releaseDateSource()).isEqualTo("wikipedia");
        assertThat(album.coverSource()).isEqualTo("wikipedia");
        assertThat(album.coverUrl()).isEqualTo("/api/albums/" + album.id() + "/cover");
        client.get().uri(album.coverUrl()).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(IMAGE);

        await().atMost(Duration.ofSeconds(20)).until(() -> artist(album.artistId()).kind() != null);
        var dervish = artist(album.artistId());
        assertThat(dervish.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(dervish.kindSource()).isEqualTo("wikipedia");
        assertThat(dervish.members()).extracting(ArtistDTO.Ref::name).contains("Cathy Jordan", "Michael Holmes");
    }

    private AlbumDTO album(String id) {
        return client.get().uri("/api/albums/{id}", id).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private ArtistDTO artist(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }
}
