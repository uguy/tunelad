package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.tunelad.AbstractApiTest;
import org.tunelad.media.TestAudio;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The irishtune.info source end to end, through the whole application: an upload by Dervish on "At the End of the Day"
 * gets its release year (as 1 January), a cover served by the app and its Band members, all with {@code irishtune} as
 * their source, from a local server serving the recorded pages.
 */
@TestPropertySource(properties = {"tunelad.enrichment.sources=irishtune", "tunelad.enrichment.cover.allow-private=true"})
class EnrichmentIrishtuneEndToEndTest extends AbstractApiTest {

    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 5, 6, 7, 8};

    private static final HttpServer IRISHTUNE = start();

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/album-search.php", exchange -> reply(exchange, "text/html", read("search-dervish.html")));
            server.createContext("/album/Drv+3/", exchange -> reply(exchange, "text/html", read("album-drv3.html")
                    .replace("https://m.media-amazon.com/images/I/41M57Z1EQDL._SX1200_QL90_.jpg",
                            "http://localhost:" + exchange.getHttpContext().getServer().getAddress().getPort() + "/cover.jpg")));
            server.createContext("/cover.jpg", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "image/jpeg");
                exchange.sendResponseHeaders(200, IMAGE.length);
                exchange.getResponseBody().write(IMAGE);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String read(String name) throws IOException {
        return new ClassPathResource("irishtune/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void reply(HttpExchange exchange, String type, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @DynamicPropertySource
    static void irishtune(DynamicPropertyRegistry registry) {
        registry.add("tunelad.enrichment.irishtune-url", () -> "http://localhost:" + IRISHTUNE.getAddress().getPort());
    }

    @AfterAll
    static void stopIrishtune() {
        IRISHTUNE.stop(0);
    }

    @Test
    void an_upload_gets_its_year_cover_and_band_members_from_irishtune() {
        var parts = new HashMap<String, String>(Map.of("title", "Reels", "artist", "Dervish", "album", "At the End of the Day"));
        parts.put("setId", null);
        var uploaded = uploadFile(parts, named("a.mp3", TestAudio.tagged("mp3", Map.of()))).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        await().atMost(Duration.ofSeconds(20)).until(() -> album(uploaded.albumId()).coverUrl() != null);

        var album = album(uploaded.albumId());
        assertThat(album.releaseDate()).isEqualTo(LocalDate.of(1996, 1, 1));
        assertThat(album.releaseDateSource()).isEqualTo("irishtune");
        assertThat(album.coverSource()).isEqualTo("irishtune");
        assertThat(album.coverUrl()).isEqualTo("/api/albums/" + album.id() + "/cover");
        client.get().uri(album.coverUrl()).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(IMAGE);

        await().atMost(Duration.ofSeconds(20)).until(() -> artist(album.artistId()).kind() != null);
        var dervish = artist(album.artistId());
        assertThat(dervish.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(dervish.kindSource()).isEqualTo("irishtune");
        assertThat(dervish.members()).extracting(ArtistDTO.Ref::name).contains("Cathy Jordan", "Michael Holmes", "Brian McDonagh");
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
