package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The thesession.org recordings client against a local server answering with recorded responses. */
class ThesessionRecordingSourceTest {

    HttpServer server;
    ThesessionRecordingSource source;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/recordings/search", exchange -> {
            var query = exchange.getRequestURI().getQuery().toLowerCase();
            if (query.contains("slow")) {
                sleep(4000);
            }
            reply(exchange, 200, query.contains("lonesome") || query.contains("slow")
                    ? fixture("thesession/recordings-search.json").replace("The Lonesome Touch", query.contains("slow") ? "Slow Air" : "The Lonesome Touch")
                    : "{\"q\":\"x\",\"format\":\"json\",\"pages\":0,\"page\":1,\"total\":0,\"recordings\":[]}");
        });
        server.createContext("/recordings/1", exchange -> reply(exchange, 200, fixture("thesession/recording-1.json")));
        server.createContext("/tunes/150", exchange -> reply(exchange, 200, "{\"id\":150,\"name\":\"Paddy Fahy's\",\"type\":\"reel\",\"settings\":[{\"key\":\"Gmajor\",\"abc\":\"GABc dedB|\"}]}"));
        server.createContext("/tunes/139", exchange -> reply(exchange, 404, "{}"));
        server.createContext("/recordings/500", exchange -> reply(exchange, 503, ""));
        server.start();
        source = new ThesessionRecordingSource(url(), Duration.ofSeconds(2));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    @Test
    void is_the_thesession_source() {
        assertThat(source.id()).isEqualTo("thesession");
    }

    @Test
    void finds_a_recording_with_the_tunes_of_its_tracks() {
        var recording = source.findRecording("martin hayes and dennis cahill", "  the lonesome touch ").block();

        assertThat(recording.id()).isEqualTo(1);
        assertThat(recording.name()).isEqualTo("The Lonesome Touch");
        assertThat(recording.artist()).isEqualTo("Martin Hayes And Dennis Cahill");
        assertThat(recording.tracks().subList(0, 2)).containsExactly(java.util.List.of(150), java.util.List.of(139));
        assertThat(recording.tracks().get(2)).startsWith(841, 5503, 1423);
    }

    @Test
    void finds_the_tunes_of_a_track_with_their_transcription_and_no_author() {
        var tunes = source.findTunes("martin hayes and dennis cahill", "The Lonesome Touch", 1).collectList().block();

        assertThat(tunes).hasSize(1);
        assertThat(tunes.get(0).sourceId()).isEqualTo(150);
        assertThat(tunes.get(0).author()).isNull();
        assertThat(tunes.get(0).abc()).isEqualTo("X:1\nT:Paddy Fahy's\nM:4/4\nL:1/8\nK:G\nGABc dedB|");
    }

    @Test
    void a_tune_thesession_does_not_know_is_left_out_and_a_missing_place_has_none() {
        assertThat(source.findTunes(null, "The Lonesome Touch", 2).collectList().block()).isEmpty();
        assertThat(source.findTunes(null, "The Lonesome Touch", 99).collectList().block()).isEmpty();
        assertThat(source.findTunes("Nobody", "Nothing Here", 1).collectList().block()).isEmpty();
    }

    @Test
    void a_failing_recording_lookup_fails_the_tunes() {
        server.removeContext("/recordings/1");
        server.createContext("/recordings/1", exchange -> reply(exchange, 503, ""));

        assertThatThrownBy(() -> source.findTunes(null, "The Lonesome Touch", 1).collectList().block()).isNotNull();
    }

    @Test
    void a_recording_by_another_artist_is_not_the_one() {
        assertThat(source.findRecording("Planxty", "The Lonesome Touch").blockOptional()).isEmpty();
    }

    @Test
    void an_unknown_recording_is_empty() {
        assertThat(source.findRecording("Nobody", "Nothing Here").blockOptional()).isEmpty();
    }

    @Test
    void thesession_exposes_no_album_or_artist_details() {
        assertThat(source.findAlbum("Martin Hayes And Dennis Cahill", "The Lonesome Touch").blockOptional()).isEmpty();
        assertThat(source.findArtist("Martin Hayes And Dennis Cahill").blockOptional()).isEmpty();
    }

    @Test
    void an_error_answer_fails() {
        server.removeContext("/recordings/1");
        server.createContext("/recordings/1", exchange -> reply(exchange, 503, ""));

        assertThatThrownBy(() -> source.findRecording(null, "The Lonesome Touch").block()).isNotNull();
    }

    @Test
    void an_unreachable_server_fails() {
        var port = server.getAddress().getPort();
        server.stop(0);
        var unreachable = new ThesessionRecordingSource("http://localhost:" + port, Duration.ofSeconds(2));

        assertThatThrownBy(() -> unreachable.findRecording(null, "The Lonesome Touch").block()).isNotNull();
    }

    @Test
    void a_slow_server_times_out() {
        assertThatThrownBy(() -> source.findRecording(null, "Slow Air").block())
                .hasRootCauseInstanceOf(java.util.concurrent.TimeoutException.class);
    }

    private static String fixture(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }
}
