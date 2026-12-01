package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.TrackService;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.internal.TuneSource;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the endpoints that enrich on request share: two stub sources (the first asked is {@code stub}, then {@code stub2}) in
 * place of the real ones, a local server for the images they point to, a thesession.org that knows Cooley's (27) and
 * The Kesh (28), and the helpers that make the entities to enrich. Stubs are put back before each test.
 */
@Import(OnRequestTest.Stubs.class)
@TestPropertySource(properties = {"tunelad.enrichment.sources=stub,stub2", "tunelad.enrichment.cover.allow-private=true",
        "tunelad.enrichment.on-request-timeout=3s"})
abstract class OnRequestTest extends AbstractApiTest {

    static final StubSource STUB = new StubSource("stub");
    static final StubSource STUB2 = new StubSource("stub2");

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3};

    @TestConfiguration
    static class Stubs {
        @Bean
        EnrichmentSource stub() {
            return STUB;
        }

        @Bean
        EnrichmentSource stub2() {
            return STUB2;
        }

        /** thesession.org knows Cooley's (27) and The Kesh (28). */
        @Bean
        @Primary
        TuneSource tuneSource() {
            return id -> switch (id) {
                case 27 -> Mono.just(new TuneSource.SourceTune(27, "Cooley's", List.of(), null, DanceType.REEL, "Edorian", "X:1\nT:Cooley's\nK:Edor\nEBBA|"));
                case 28 -> Mono.just(new TuneSource.SourceTune(28, "The Kesh", List.of(), null, DanceType.JIG, "Gmajor", "X:1\nT:The Kesh\nK:G\nGAB|"));
                default -> Mono.empty();
            };
        }
    }

    @Autowired
    protected TrackService trackService;

    private static HttpServer images;

    private final List<Disposable> streams = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void serveImages() throws IOException {
        images = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        images.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, PNG.length);
            exchange.getResponseBody().write(PNG);
            exchange.close();
        });
        images.start();
    }

    @AfterAll
    static void stopImages() {
        images.stop(0);
    }

    @BeforeEach
    void stubsAreBlank() {
        STUB.reset();
        STUB2.reset();
    }

    @AfterEach
    void closeStreams() {
        streams.forEach(Disposable::dispose);
        streams.clear();
    }

    /** Where the stubs serve an image from. */
    static URI image(String name) {
        return URI.create("http://localhost:" + images.getAddress().getPort() + "/" + name + ".png");
    }

    /** The live stream: the "type:data" lines it receives. */
    List<String> follow() {
        var received = new CopyOnWriteArrayList<String>();
        var result = client.get().uri("/api/live").accept(MediaType.TEXT_EVENT_STREAM).exchange()
                .returnResult(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
        streams.add(result.getResponseBody().filter(event -> event.event() != null)
                .subscribe(event -> received.add(event.event() + ":" + event.data()), error -> { }));
        return received;
    }

    static long announced(List<String> stream, String name, String id) {
        return stream.stream().filter(line -> line.startsWith(name + ":") && line.contains("\"" + id + "\"")).count();
    }

    /** An Album made by hand, as alice. */
    AlbumDTO album(String title, String artist) {
        return client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", title, "artist", artist)).exchange()
                .expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    AlbumDTO getAlbum(String id) {
        return client.get().uri("/api/albums/{id}", id).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    ArtistDTO getArtist(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    WebTestClient.ResponseSpec enrich(String kind, String id, String token) {
        return client.post().uri("/api/" + kind + "/{id}/enrich", id).headers(h -> {
            if (token != null) h.setBearerAuth(token);
        }).exchange();
    }

    WebTestClient.ResponseSpec enrich(String kind, String id) {
        return enrich(kind, id, UPLOADER_TOKEN);
    }
}
