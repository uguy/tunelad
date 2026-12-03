package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.tunelad.tune.DanceType;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The track list from thesession.org's recordings: a track is titled by the names of its tunes, which are fetched one by one. */
class ThesessionTrackListTest {

    HttpServer server;
    ThesessionRecordingSource source;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/recordings/search", exchange -> {
            var query = URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
            var id = query.contains("Two Tracks") ? 7 : query.contains("Unknown Tune") ? 8 : query.contains("Empty") ? 9 : query.contains("Broken") ? 10 : 0;
            reply(exchange, 200, id == 0 ? "{\"recordings\":[]}"
                    : "{\"recordings\":[{\"id\":" + id + ",\"name\":\"" + query.replaceAll(".*q=([^&]*).*", "$1") + "\",\"artist\":{\"name\":\"Dervish\"}}]}");
        });
        server.createContext("/recordings/7", exchange -> reply(exchange, 200, recording(7, "Two Tracks", "[" + track(150) + "," + track(151, 152) + "]")));
        server.createContext("/recordings/8", exchange -> reply(exchange, 200, recording(8, "Unknown Tune", "[" + track(150) + "," + track(404) + "]")));
        server.createContext("/recordings/9", exchange -> reply(exchange, 200, recording(9, "Empty", "[]")));
        server.createContext("/recordings/10", exchange -> reply(exchange, 503, "{}"));
        server.createContext("/tunes/150", exchange -> reply(exchange, 200, "{\"id\":150,\"name\":\"Cooley's\",\"type\":\"reel\"}"));
        server.createContext("/tunes/151", exchange -> reply(exchange, 200, "{\"id\":151,\"name\":\"The Kesh\",\"type\":\"jig\"}"));
        server.createContext("/tunes/152", exchange -> reply(exchange, 200, "{\"id\":152,\"name\":\"Morrison's\",\"type\":\"jig\"}"));
        server.createContext("/tunes/404", exchange -> reply(exchange, 404, "{}"));
        server.start();
        source = new ThesessionRecordingSource("http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(2));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static String recording(int id, String name, String tracks) {
        return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"artist\":{\"name\":\"Dervish\"},\"tracks\":" + tracks + "}";
    }

    private static String track(int... tunes) {
        return "{\"tunes\":[" + java.util.Arrays.stream(tunes).mapToObj(id -> "{\"id\":" + id + "}").collect(java.util.stream.Collectors.joining(",")) + "]}";
    }

    @Test
    void a_track_is_titled_by_the_names_of_its_tunes_joined_with_a_slash_and_lists_them() {
        var tracks = source.findTrackList("Dervish", "Two Tracks").collectList().block();

        assertThat(tracks).containsExactly(
                new TrackFinding(1, "Cooley's", List.of(new TrackFinding.Tune("Cooley's", DanceType.REEL, 150))),
                new TrackFinding(2, "The Kesh / Morrison's", List.of(new TrackFinding.Tune("The Kesh", DanceType.JIG, 151),
                        new TrackFinding.Tune("Morrison's", DanceType.JIG, 152))));
    }

    @Test
    void a_tune_thesession_does_not_know_makes_the_whole_list_unknown() {
        assertThat(source.findTrackList("Dervish", "Unknown Tune").collectList().block()).isEmpty();
    }

    @Test
    void an_unknown_recording_or_one_without_tracks_has_no_list() {
        assertThat(source.findTrackList("Dervish", "Nothing Here").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Dervish", "Empty").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Dervish", " ").collectList().block()).isEmpty();
    }

    @Test
    void a_recording_by_another_artist_is_not_the_album() {
        assertThat(source.findTrackList("Planxty", "Two Tracks").collectList().block()).isEmpty();
    }

    @Test
    void a_failing_lookup_fails_the_list_so_that_the_source_is_skipped() {
        assertThatThrownBy(() -> source.findTrackList("Dervish", "Broken").collectList().block()).isNotNull();
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
