package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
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
 * The Wikipedia source end to end, through the whole application: an upload by Dervish on "Live in Palma" gets its
 * Band, members, release date and a cover served by the app, all with {@code wikipedia} as their source, from a local
 * server answering like the MediaWiki API.
 */
@TestPropertySource(properties = {"tunelad.enrichment.sources=wikipedia", "tunelad.enrichment.cover.allow-private=true"})
class EnrichmentWikipediaEndToEndTest extends AbstractApiTest {

    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4};

    private static final HttpServer WIKIPEDIA = start();

    private static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/w/api.php", exchange -> {
                var query = java.net.URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8).toLowerCase();
                if (query.contains("list=search")) {
                    reply(exchange, query.contains("album") ? "{\"query\":{\"search\":[{\"title\":\"Live in Palma\"}]}}"
                            : "{\"query\":{\"search\":[{\"title\":\"Dervish (band)\"}]}}");
                } else if (query.contains("action=parse")) {
                    var fixture = query.contains("dervish") ? "dervish-lead.wikitext" : "album-palma.wikitext";
                    reply(exchange, "{\"parse\":{\"wikitext\":" + json(read(fixture)) + "}}");
                } else {
                    reply(exchange, "{\"query\":{\"pages\":[{\"imageinfo\":[{\"url\":\"http://localhost:"
                            + exchange.getHttpContext().getServer().getAddress().getPort() + "/cover.jpg\"}]}]}}");
                }
            });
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
        return new org.springframework.core.io.ClassPathResource("wikipedia/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private static void reply(HttpExchange exchange, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @DynamicPropertySource
    static void wikipedia(DynamicPropertyRegistry registry) {
        registry.add("tunelad.enrichment.wikipedia-url", () -> "http://localhost:" + WIKIPEDIA.getAddress().getPort());
    }

    @AfterAll
    static void stopWikipedia() {
        WIKIPEDIA.stop(0);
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
