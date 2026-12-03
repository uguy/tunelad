package org.tunelad.track;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTrack.Listed;
import org.junit.jupiter.api.AfterEach;
import reactor.core.Disposable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** What the tests of editing, arranging and deleting Albums share. */
abstract class AlbumTestSupport extends AbstractApiTest {

    static final String BOB_TOKEN = TestTokens.bearer("bob", "Bob Smith");

    @Autowired
    TrackService trackService;

    private final List<Disposable> streams = new ArrayList<>();

    @AfterEach
    void closeStreams() {
        streams.forEach(Disposable::dispose);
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

    TrackDTO getTrack(String id) {
        return client.get().uri("/api/tracks/{id}", id).exchange().expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    /** A Track with audio uploaded by this account, on the Album of this title and Artist when both are given. */
    TrackDTO upload(String title, String artist, String album, String token) {
        var parts = new HashMap<String, String>();
        parts.put("title", title);
        parts.put("description", "A reel");
        if (artist != null) parts.put("artist", artist);
        if (album != null) parts.put("album", album);
        return upload(parts, KNEES_UP_MP3, token).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    TrackDTO alices(String title, String artist, String album) {
        return upload(title, artist, album, UPLOADER_TOKEN);
    }

    /** A Catalogue Track at a position of the Album. */
    TrackDTO catalogue(String albumId, String title, int position) {
        return trackService.execute(new AddCatalogueTrack(albumId, title, position, List.of(new Listed(title, null)), accountOf(UPLOADER_TOKEN)))
                .block(Duration.ofSeconds(30));
    }

    WebTestClient.ResponseSpec send(org.springframework.http.HttpMethod method, String uri, Object body, String token, Object... vars) {
        var request = client.method(method).uri(uri, vars).headers(h -> {
            if (token != null) h.setBearerAuth(token);
        });
        return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).bodyValue(body)).exchange();
    }

    /** The ids of the Album's Tracks in order, with their positions. */
    List<String> order(String albumId) {
        return getAlbum(albumId).tracks().stream().map(TrackDTO::id).toList();
    }

    List<Integer> positions(String albumId) {
        return getAlbum(albumId).tracks().stream().map(TrackDTO::albumPosition).toList();
    }

    /** Opens the live stream; what it carries is "type:data" lines. */
    /** Follows the live stream from now on: what the test set up has been delivered first, so that it is not counted. */
    List<String> follow() {
        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(15))
                .until(() -> count("event_publication", "completion_date IS NULL") == 0);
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
}
