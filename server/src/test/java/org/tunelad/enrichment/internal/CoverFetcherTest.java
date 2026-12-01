package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The cover download of the enrichment spec's "Covers are copied, not hotlinked", against a local server. */
class CoverFetcherTest {

    private static final byte[] IMAGE = {(byte) 0xff, (byte) 0xd8, 1, 2, 3, 4, 5, 6};

    HttpServer server;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/cover.jpg", exchange -> reply(exchange, 200, "image/jpeg; charset=binary", IMAGE));
        server.createContext("/big.jpg", exchange -> reply(exchange, 200, "image/jpeg", new byte[2000]));
        server.createContext("/page.html", exchange -> reply(exchange, 200, "text/html", "<html/>".getBytes()));
        server.createContext("/vector.svg", exchange -> reply(exchange, 200, "image/svg+xml", "<svg/>".getBytes()));
        server.createContext("/missing.jpg", exchange -> reply(exchange, 404, "text/plain", new byte[0]));
        server.createContext("/moved.jpg", exchange -> {
            exchange.getResponseHeaders().add("Location", "/cover.jpg");
            reply(exchange, 302, "text/plain", new byte[0]);
        });
        server.createContext("/loop.jpg", exchange -> {
            exchange.getResponseHeaders().add("Location", "/loop.jpg");
            reply(exchange, 302, "text/plain", new byte[0]);
        });
        server.createContext("/slow.jpg", exchange -> {
            try {
                Thread.sleep(4000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            reply(exchange, 200, "image/jpeg", IMAGE);
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private CoverFetcher fetcher(boolean allowPrivate) {
        return new CoverFetcher(org.springframework.web.reactive.function.client.WebClient.builder(), new EnrichmentProperties(List.of("thesession"), Duration.ofSeconds(10),
                new EnrichmentProperties.Cover(DataSize.ofBytes(1000), Duration.ofSeconds(2), allowPrivate), new EnrichmentProperties.MusicBrainz("https://example.org"), Duration.ofSeconds(30), true, Duration.ofDays(7)));
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + server.getAddress().getPort() + path);
    }

    @Test
    void copies_an_image_with_its_content_type() {
        var image = fetcher(true).fetch(url("/cover.jpg")).block();

        assertThat(image.bytes()).isEqualTo(IMAGE);
        assertThat(image.contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void follows_a_redirect() {
        assertThat(fetcher(true).fetch(url("/moved.jpg")).block().bytes()).isEqualTo(IMAGE);
    }

    @Test
    void an_endless_redirect_is_given_up() {
        assertThat(fetcher(true).fetch(url("/loop.jpg")).blockOptional()).isEmpty();
    }

    @Test
    void a_too_large_image_is_not_copied() {
        assertThat(fetcher(true).fetch(url("/big.jpg")).blockOptional()).isEmpty();
    }

    @Test
    void something_that_is_not_a_raster_image_is_not_copied() {
        assertThat(fetcher(true).fetch(url("/page.html")).blockOptional()).isEmpty();
        assertThat(fetcher(true).fetch(url("/vector.svg")).blockOptional()).isEmpty();
    }

    @Test
    void an_error_answer_is_not_copied() {
        assertThat(fetcher(true).fetch(url("/missing.jpg")).blockOptional()).isEmpty();
    }

    @Test
    void a_slow_server_is_given_up() {
        assertThat(fetcher(true).fetch(url("/slow.jpg")).blockOptional()).isEmpty();
    }

    @Test
    void an_unreachable_server_is_not_copied() {
        var gone = url("/cover.jpg");
        server.stop(0);

        assertThat(fetcher(true).fetch(gone).blockOptional()).isEmpty();
    }

    @Test
    void a_private_address_is_not_fetched() {
        assertThat(fetcher(false).fetch(url("/cover.jpg")).blockOptional()).isEmpty();
        assertThat(fetcher(false).fetch(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/cover.jpg")).blockOptional()).isEmpty();
        assertThat(fetcher(false).fetch(URI.create("http://169.254.169.254/latest/meta-data")).blockOptional()).isEmpty();
    }

    @Test
    void a_scheme_other_than_http_is_not_fetched() {
        assertThat(fetcher(true).fetch(URI.create("file:///etc/passwd")).blockOptional()).isEmpty();
    }

    @Test
    void private_addresses_are_recognised() throws Exception {
        for (var host : List.of("10.1.2.3", "192.168.0.1", "172.16.0.1", "127.0.0.1", "169.254.1.1", "0.0.0.0", "::1", "fd00::1", "fe80::1")) {
            assertThat(CoverFetcher.isPrivate(java.net.InetAddress.getByName(host))).as(host).isTrue();
        }
        assertThat(CoverFetcher.isPrivate(java.net.InetAddress.getByName("93.184.216.34"))).isFalse();
    }

    private static void reply(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }
}
