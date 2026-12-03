package org.tunelad;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import org.tunelad.account.AccountRef;
import org.tunelad.enrichment.internal.TestEnrichmentSourceConfiguration.TestEnrichmentSource;
import org.tunelad.media.internal.DisabledMediaProcessors;
import org.tunelad.set.SetDTO;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.internal.TestAlbumDumpConfiguration.TestAlbumDump;
import org.tunelad.tune.TuneDTO;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Base for black-box REST API tests: the full application on a random port, backed by a
 * Testcontainers PostgreSQL, emptied before each test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestContainerDefinitions.class, DisabledMediaProcessors.class, TestApiTestConfiguration.class})
@TestPropertySource(properties = {
        "tunelad.test.stub.ffmpeg=true",
        "tunelad.test.stub.ffprobe=true"
})
public abstract class AbstractApiTest {

    protected static final String KNEES_UP_MP3 = "audio/Knees_Up.mp3";
    protected static final String FULL_KNEES_UP_MP3 = "mp3/Knees_Up.mp3";
    protected static final String MOSSY_BANKS_MP3 = "mp3/Stephen_Doherty_Patrick_Doocey-Mossy_banks_Ravens_rock.mp3";

    /** Uploads authenticate as alice with a bearer token, which also spares them the CSRF token. */
    protected static final String UPLOADER_TOKEN = TestTokens.bearer("alice", "Alice Liddell");

    @LocalServerPort
    protected int port;

    protected WebTestClient client;

    @Autowired
    protected DatabaseClient db;

    @Autowired
    private EventRecorder eventRecorder;

    @Autowired
    private TestStubHttpServer stubHttpServer;

    @Autowired
    private TestTuneSource tuneSource;

    @Autowired
    private TestEnrichmentSource enrichmentSource;

    @Autowired
    private TestAlbumDump albumDump;

    @Autowired
    private TestTuneChangedRecorder tuneChangedRecorder;

    private String defaultSetId;

    @BeforeEach
    void emptyDatabase() {
        defaultSetId = null;
        client = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(30))
                // Play responses can carry whole MP3 fixtures, above the 256 KB default.
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();
        TestEventPublications.awaitNoPending(db);
        eventRecorder.clear();
        stubHttpServer.reset();
        tuneSource.reset();
        enrichmentSource.reset();
        albumDump.set(reactor.core.publisher.Flux.empty());
        tuneChangedRecorder.clear();
        // Empties the tables of every module, whichever owns them; the schema stays, as Liquibase only creates it at startup.
        db.sql("TRUNCATE event_publication, account_accounts, track_tracks, track_performances, track_artists, track_albums, search_tracks, search_albums, media_files, media_covers, favourite_favourites, comment_comments, playlist_playlists, tune_tunes, set_sets, enrichment_attempts CASCADE")
                .then()
                .block(Duration.ofSeconds(30));
    }

    @AfterEach
    void waitForModuleListeners() {
        // Let asynchronous listeners finish before a Spring context can be evicted.
        TestEventPublications.awaitNoPending(db);
    }

    /** The number of rows of a table, optionally only those matching a condition. */
    protected long count(String table, String where) {
        var sql = "SELECT count(*) AS n FROM " + table + (where == null ? "" : " WHERE " + where);
        return db.sql(sql).map(row -> row.get("n", Long.class)).one().block(Duration.ofSeconds(30));
    }

    /** A file made of these bytes with this name, to upload (the API tells the format by the name). */
    protected static Resource named(String filename, byte[] bytes) {
        return new org.springframework.core.io.ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
    }

    /** Uploads a track as alice; a null value omits that part, and a null fixture omits the file part. */
    protected WebTestClient.ResponseSpec upload(Map<String, String> parts, String fixture) {
        return upload(parts, fixture, UPLOADER_TOKEN);
    }

    /** Uploads a track with the given bearer token, or anonymously when it is null. */
    protected WebTestClient.ResponseSpec upload(Map<String, String> parts, String fixture, String token) {
        return uploadFile(parts, fixture == null ? null : new ClassPathResource(fixture), token);
    }

    /**
     * Uploads a track with the given file (streamed, so a large temporary file is not held in memory), as alice;
     * a null file omits the file part. The part's file name is the resource's.
     */
    protected WebTestClient.ResponseSpec uploadFile(Map<String, String> parts, Resource file) {
        return uploadFile(parts, file, UPLOADER_TOKEN);
    }

    private WebTestClient.ResponseSpec uploadFile(Map<String, String> parts, Resource file, String token) {
        var builder = new MultipartBodyBuilder();
        // Every track records a Set: uploads get a default one unless the test says otherwise (a null value omits it)
        if (!parts.containsKey("setId")) builder.part("setId", defaultSetId());
        // Tests upload the same fixtures again and again: they are stored twice unless the test says otherwise (a null value omits it)
        if (!parts.containsKey("allowDuplicate")) builder.part("allowDuplicate", "true");
        parts.forEach((name, value) -> {
            if (value != null) builder.part(name, value);
        });
        if (file != null) builder.part("file", file);
        return client.post().uri("/api/tracks")
                .headers(headers -> {
                    if (token != null) headers.setBearerAuth(token);
                })
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .exchange();
    }

    /** A Set of one Tune, created on first use in each test. */
    protected String defaultSetId() {
        if (defaultSetId == null) {
            defaultSetId = createSet(createTune("Cooley's", "reel")).id();
        }
        return defaultSetId;
    }

    /** Creates a Tune by hand, as alice, and returns its id. */
    protected String createTune(String name, String danceType) {
        return client.post().uri("/api/tunes").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("name", name, "danceType", danceType))
                .exchange().expectStatus().isCreated().expectBody(TuneDTO.class).returnResult().getResponseBody().id();
    }

    /** Creates, as alice, the Set of these Tunes in order (or finds it). */
    protected SetDTO createSet(String... tuneIds) {
        return client.post().uri("/api/sets").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("tuneIds", List.of(tuneIds)))
                .exchange().expectStatus().is2xxSuccessful().expectBody(SetDTO.class).returnResult().getResponseBody();
    }

    /** Uploads a track as alice, checks it was created, and returns the stored track from the response. */
    protected TrackDTO uploadOk(String title, String description, String fixture) {
        return upload(Map.of("title", title, "description", description), fixture)
                .expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    /** Puts a track edit (a JSON object) with the given bearer token, or anonymously when it is null. */
    protected WebTestClient.ResponseSpec edit(String id, Map<String, ?> body, String token) {
        return client.put().uri("/api/tracks/{id}", id)
                .headers(headers -> {
                    if (token != null) headers.setBearerAuth(token);
                })
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange();
    }

    /** Deletes a track with the given bearer token, or anonymously when it is null. */
    protected WebTestClient.ResponseSpec delete(String id, String token) {
        return client.delete().uri("/api/tracks/{id}", id)
                .headers(headers -> {
                    if (token != null) headers.setBearerAuth(token);
                })
                .exchange();
    }

    /** Requests playback with "Range: bytes=0-", as a browser audio element does (see design.md). */
    protected WebTestClient.ResponseSpec play(String id) {
        return play(id, "bytes=0-");
    }

    /** Requests playback with the given Range header value; null sends no Range header. */
    protected WebTestClient.ResponseSpec play(String id, String range) {
        var request = client.get().uri("/api/tracks/{id}/play", id);
        if (range != null) request.header(HttpHeaders.RANGE, range);
        return request.exchange();
    }

    /** The account a bearer token authenticates as. */
    protected AccountRef accountOf(String token) {
        return client.get().uri("/api/me").headers(headers -> headers.setBearerAuth(token)).exchange()
                .expectStatus().isOk()
                .expectBody(AccountRef.class).returnResult().getResponseBody();
    }

    protected List<TrackDTO> listTracks() {
        return client.get().uri("/api/tracks?limit=100").exchange()
                .expectStatus().isOk()
                .expectBody(org.tunelad.track.TrackPage.class).returnResult().getResponseBody().items();
    }

    protected TrackDTO trackTitled(String title) {
        return listTracks().stream()
                .filter(t -> title.equals(t.title()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No track titled " + title));
    }
}
