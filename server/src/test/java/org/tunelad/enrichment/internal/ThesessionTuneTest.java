package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.tunelad.tune.DanceType;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** thesession.org's Tune for "Enrich a Tune on request": by its id, or by a single match on name and Dance type. */
class ThesessionTuneTest {

    HttpServer server;
    ThesessionRecordingSource source;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/tunes/search", exchange -> {
            var query = exchange.getRequestURI().getQuery().toLowerCase();
            reply(exchange, 200, query.contains("cooley") ? "{\"tunes\":[{\"id\":27,\"name\":\"Cooley's\",\"type\":\"reel\"},"
                    + "{\"id\":28,\"name\":\"Cooley's Hornpipe\",\"type\":\"hornpipe\"},{\"id\":29,\"name\":\"Cooley's\",\"type\":\"jig\"}]}"
                    : query.contains("twin") ? "{\"tunes\":[{\"id\":50,\"name\":\"Twin\",\"type\":\"reel\"},{\"id\":51,\"name\":\"twin\",\"type\":\"reel\"}]}"
                    : "{\"tunes\":[]}");
        });
        server.createContext("/tunes/27", exchange -> reply(exchange, 200,
                "{\"id\":27,\"name\":\"Cooley's\",\"type\":\"reel\",\"settings\":[{\"key\":\"Edorian\",\"abc\":\"EBBA B2 EB|\"}]}"));
        server.createContext("/tunes/404", exchange -> reply(exchange, 404, "{}"));
        server.createContext("/tunes/500", exchange -> reply(exchange, 503, ""));
        server.start();
        source = new ThesessionRecordingSource("http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(2));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void by_its_id_the_tune_has_a_transcription_and_a_key_and_no_author() {
        var tune = source.findTune(27, "anything", null).block();

        assertThat(tune.sourceId()).isEqualTo(27);
        assertThat(tune.key()).isEqualTo("Edorian");
        assertThat(tune.abc()).contains("T:Cooley's").contains("K:Edor").contains("EBBA B2 EB|");
        assertThat(tune.author()).isNull();
    }

    @Test
    void a_single_match_on_name_and_dance_type_is_the_tune() {
        assertThat(source.findTune(null, "Cooley's", DanceType.REEL).block().sourceId()).isEqualTo(27);
    }

    @Test
    void several_matches_none_or_an_unknown_id_are_unknown() {
        assertThat(source.findTune(null, "Twin", DanceType.REEL).block()).isNull();
        assertThat(source.findTune(null, "Nothing", DanceType.REEL).block()).isNull();
        assertThat(source.findTune(404, "x", null).block()).isNull();
    }

    @Test
    void an_error_fails_the_lookup() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> source.findTune(500, "x", null).block()).isNotNull();
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }
}
