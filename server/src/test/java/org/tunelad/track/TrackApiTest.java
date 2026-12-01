package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import org.tunelad.account.AccountRef;

import reactor.core.publisher.Mono;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/**
 * Characterization tests for openspec/specs/track: one test per spec scenario, named after it.
 */
class TrackApiTest extends AbstractApiTest {

    // --- Requirement: Upload a track ---------------------------------------------------------

    @Test
    void upload_with_all_metadata() {
        var created = upload(Map.of(
                "title", "Knees Up",
                "description", "A reel and a song",
                "artist", "Breabach",
                "album", "Frenzy of the Meeting"), KNEES_UP_MP3)
                .expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult();
        var body = created.getResponseBody();

        assertThat(body).isNotNull();
        assertThat(body.id()).isNotBlank();
        assertThat(body.owner()).isEqualTo(owner(accountOf(UPLOADER_TOKEN)));
        assertThat(created.getResponseHeaders().getLocation()).hasToString("/api/tracks/" + body.id());
        assertThat(listTracks()).singleElement().satisfies(track -> {
            assertThat(track.title()).isEqualTo("Knees Up");
            assertThat(track.description()).isEqualTo("A reel and a song");
            assertThat(track.artist()).isEqualTo("Breabach");
            assertThat(track.album()).isEqualTo("Frenzy of the Meeting");
            assertThat(track.format()).isEqualTo(TrackFormat.MP3);
            assertThat(track).isEqualTo(body);
        });
    }

    @Test
    void upload_without_optional_metadata() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        assertThat(listTracks()).singleElement().satisfies(track -> {
            assertThat(track.title()).isEqualTo("Knees Up");
            assertThat(track.description()).isEqualTo("A reel and a song");
            assertThat(track.artist()).isNull();
            assertThat(track.album()).isNull();
        });
    }

    @Test
    void upload_with_only_a_file() {
        var body = upload(noSet(), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(body.title()).isEqualTo("Knees_Up");
        assertThat(body.format()).isEqualTo(TrackFormat.MP3);
        assertThat(body.owner()).isEqualTo(owner(accountOf(UPLOADER_TOKEN)));
        assertThat(body.description()).isNull();
        assertThat(body.artist()).isNull();
        assertThat(body.album()).isNull();
        assertThat(body.set()).isNull();
        assertThat(body.performances()).isEmpty();
    }

    @Test
    void required_part_missing() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song"), null)
                .expectStatus().isBadRequest();

        assertThat(listTracks()).isEmpty();
    }

    @Test
    void long_file_name() {
        var name = "a".repeat(120) + ".mp3";
        var file = new org.springframework.core.io.ByteArrayResource(readFixture(KNEES_UP_MP3)) {
            @Override public String getFilename() { return name; }
        };

        var body = uploadFile(noSet(), file).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(body.title()).isEqualTo("a".repeat(80));
    }

    @Test
    void performances_without_a_set() {
        var parts = noSet();
        parts.put("performances", "[{\"key\":\"Em\"}]");

        upload(parts, KNEES_UP_MP3).expectStatus().isBadRequest();

        assertThat(listTracks()).isEmpty();
    }

    // --- Requirement: A track may have no Set ---------------------------------------------------

    @Test
    void fetch_play_edit_and_delete_a_track_without_a_set() throws IOException {
        var id = upload(noSet(), KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody().id();

        var fetched = getTrack(id);
        assertThat(fetched.set()).isNull();
        assertThat(fetched.performances()).isEmpty();
        assertThat(play(id, null).expectStatus().isOk().expectBody(byte[].class).returnResult().getResponseBody())
                .isEqualTo(new ClassPathResource(KNEES_UP_MP3).getContentAsByteArray());
        edit(id, Map.of("title", "Knees Up"), UPLOADER_TOKEN).expectStatus().isOk();
        delete(id, UPLOADER_TOKEN).expectStatus().isNoContent();
    }

    private Map<String, String> noSet() {
        var parts = new HashMap<String, String>();
        parts.put("setId", null);
        return parts;
    }

    private static byte[] readFixture(String path) {
        try {
            return new ClassPathResource(path).getContentAsByteArray();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void created_track_can_be_fetched_from_its_location() {
        var created = upload(Map.of("title", "Knees Up", "description", "A reel and a song"), KNEES_UP_MP3)
                .expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult();

        client.get().uri(created.getResponseHeaders().getLocation().toString()).exchange()
                .expectStatus().isOk()
                .expectBody(TrackDTO.class).isEqualTo(created.getResponseBody());
    }

    @Test
    void blank_title_or_description() {
        var parts = noSet();
        parts.put("title", "  ");
        parts.put("description", "");
        parts.put("setId", "");

        var body = upload(parts, KNEES_UP_MP3).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(body.title()).isEqualTo("Knees_Up");
        assertThat(body.description()).isNull();
        assertThat(body.set()).isNull();
    }

    // --- Requirement: Accepted audio formats ----------------------------------------------------

    @ParameterizedTest
    @CsvSource({"mp3/Knees_Up.mp3, MP3", "audio/tune.m4a, M4A", "audio/tune.ogg, OGG", "audio/tune.flac, FLAC",
            "audio/tune.wav, WAV"})
    void upload_each_supported_format(String fixture, TrackFormat format) {
        var created = uploadOk("Tune", "One second of A", fixture);

        assertThat(created.format()).isEqualTo(format);
        assertThat(trackTitled("Tune").format()).isEqualTo(format);
    }

    @Test
    void extension_in_upper_case() throws IOException {
        var created = uploadFile(Map.of("title", "Tune", "description", "One second of A"), renamed("audio/tune.flac", "TUNE.FLAC"))
                .expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.format()).isEqualTo(TrackFormat.FLAC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tune.wma", "TUNE.WMA"})
    void upload_a_wma_file(String filename) {
        var created = uploadFile(Map.of("title", "Tune", "description", "Four seconds of A"),
                named(filename, org.tunelad.media.TestAudio.wma()))
                .expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.format()).isEqualTo(TrackFormat.WMA);
        assertThat(trackTitled("Tune").format()).isEqualTo(TrackFormat.WMA);
    }

    @Test
    void unsupported_file() throws IOException {
        uploadFile(Map.of("title", "Notes", "description", "Not audio"), renamed("audio/tune.wav", "notes.txt"))
                .expectStatus().isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        uploadFile(Map.of("title", "No extension", "description", "Not audio"), renamed("audio/tune.wav", "tune"))
                .expectStatus().isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);

        assertThat(listTracks()).extracting(TrackDTO::title).doesNotContain("Notes", "No extension");
        assertThat(storedAudioFiles()).isZero();
    }

    // --- Requirement: Upload size limit ---------------------------------------------------------

    private static final long MAX_FILE_SIZE = 100L * 1024 * 1024;

    @Test
    void file_over_the_limit() throws IOException {
        uploadFile(Map.of("title", "Too Big", "description", "One byte too many"), fileOfSize(MAX_FILE_SIZE + 1))
                .expectStatus().isEqualTo(HttpStatus.CONTENT_TOO_LARGE);

        assertThat(listTracks()).extracting(TrackDTO::title).doesNotContain("Too Big");
        assertThat(storedAudioFiles()).isZero();
    }

    @Test
    void file_at_the_limit() throws IOException {
        uploadFile(Map.of("title", "Just Right", "description", "Exactly 100 MB"), fileOfSize(MAX_FILE_SIZE))
                .expectStatus().isCreated();
    }

    /** A copy of a fixture under another file name, which is the name the upload's file part carries. */
    private Resource renamed(String fixture, String filename) throws IOException {
        var file = tempDir.resolve(filename);
        Files.write(file, new ClassPathResource(fixture).getContentAsByteArray());
        return new FileSystemResource(file);
    }

    /** A sparse mp3-named file of the given size, so it takes neither memory nor much disk. */
    private Resource fileOfSize(long size) throws IOException {
        var file = tempDir.resolve("big-" + size + ".mp3");
        try (var raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(size);
        }
        return new FileSystemResource(file);
    }

    private long storedAudioFiles() {
        return count("media_files", null);
    }

    @TempDir
    Path tempDir;

    @Test
    void upload_is_documented_with_its_responses() {
        client.get().uri("/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/api/tracks'].post.responses['201'].headers['Location']").exists()
                .jsonPath("$.paths['/api/tracks'].post.responses['201'].content['application/json'].schema['$ref']")
                .isEqualTo("#/components/schemas/TrackDTO")
                .jsonPath("$.paths['/api/tracks'].post.responses['400']").exists()
                .jsonPath("$.paths['/api/tracks'].post.responses['413']").exists()
                .jsonPath("$.paths['/api/tracks'].post.responses['415']").exists()
                .jsonPath("$.components.schemas.TrackDTO.properties.format.enum").value(formats ->
                        assertThat(formats).asInstanceOf(InstanceOfAssertFactories.LIST)
                                .contains("MP3", "M4A", "OGG", "FLAC", "WAV"));
    }

    // --- Requirement: Assign a unique identifier to each track --------------------------------

    @Test
    void two_uploads_with_the_same_title() {
        uploadOk("Knees Up", "first", KNEES_UP_MP3);
        uploadOk("Knees Up", "second", KNEES_UP_MP3);

        assertThat(listTracks())
                .hasSize(2)
                .extracting(TrackDTO::id)
                .doesNotContainNull()
                .doesNotHaveDuplicates();
    }

    // --- Requirement: List tracks -------------------------------------------------------------

    @Test
    void library_with_tracks() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        uploadOk("Mossy Banks", "Two reels", MOSSY_BANKS_MP3);

        var alice = accountOf(UPLOADER_TOKEN);

        assertThat(listTracks())
                .extracting(TrackDTO::title, TrackDTO::description, TrackDTO::format, TrackDTO::owner)
                .containsExactlyInAnyOrder(
                        tuple("Knees Up", "A reel and a song", TrackFormat.MP3, owner(alice)),
                        tuple("Mossy Banks", "Two reels", TrackFormat.MP3, owner(alice)));
    }

    @Test
    void empty_library() {
        client.get().uri("/api/tracks").exchange()
                .expectStatus().isOk()
                .expectBody().json("{\"items\":[],\"nextCursor\":null}");
    }

    // --- Requirement: Get a track by id -------------------------------------------------------

    @Test
    void existing_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var listed = trackTitled("Knees Up");

        client.get().uri("/api/tracks/{id}", listed.id()).exchange()
                .expectStatus().isOk()
                .expectBody(TrackDTO.class).isEqualTo(listed);
    }

    @Test
    void unknown_id() {
        client.get().uri("/api/tracks/{id}", "no-such-track").exchange()
                .expectStatus().isNotFound();
    }

    // --- Requirement: Uploading requires authentication -----------------------------------------

    @Test
    void anonymous_upload() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song"), KNEES_UP_MP3, null)
                .expectStatus().isUnauthorized()
                .expectHeader().doesNotExist(HttpHeaders.LOCATION);

        assertThat(listTracks()).extracting(TrackDTO::title).doesNotContain("Knees Up");
    }

    // --- Requirement: Every track has an owner -------------------------------------------------

    @Test
    void owner_is_the_uploader() {
        var alice = accountOf(UPLOADER_TOKEN);

        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        var owner = trackTitled("Knees Up").owner();
        assertThat(owner.id()).isEqualTo(alice.id());
        assertThat(owner.displayName()).isEqualTo("Alice Liddell");
    }

    @Test
    void owner_on_a_single_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        var track = client.get().uri("/api/tracks/{id}", id).exchange()
                .expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(track.owner()).isEqualTo(owner(accountOf(UPLOADER_TOKEN)));
    }

    @Test
    void owners_of_different_uploaders() {
        var bobToken = TestTokens.bearer("bob", "Bob Smith");
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        upload(Map.of("title", "Mossy Banks", "description", "Two reels"), MOSSY_BANKS_MP3, bobToken)
                .expectStatus().isCreated();

        assertThat(trackTitled("Knees Up").owner()).isEqualTo(owner(accountOf(UPLOADER_TOKEN)));
        assertThat(trackTitled("Mossy Banks").owner()).isEqualTo(owner(accountOf(bobToken)));
    }

    // --- Requirement: Browse tracks without logging in -----------------------------------------
    // The client sends no session or token unless a test adds one.

    @Test
    void anonymous_list() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        client.get().uri("/api/tracks").exchange()
                .expectStatus().isOk()
                .expectBody(TrackPage.class).value(page ->
                        assertThat(page.items()).extracting(TrackDTO::title).containsExactly("Knees Up"));
    }

    @Test
    void anonymous_get() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        client.get().uri("/api/tracks/{id}", trackTitled("Knees Up").id()).exchange()
                .expectStatus().isOk();
    }

    // --- Requirement: Edit a track's metadata -----------------------------------------------------

    private static final String BOB_TOKEN = TestTokens.bearer("bob", "Bob Smith");

    @Test
    void owner_edits_all_metadata() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song", "artist", "Breabach"), KNEES_UP_MP3)
                .expectStatus().isCreated();
        var before = trackTitled("Knees Up");

        var updated = edit(before.id(), Map.of(
                "title", "Knees Up (live)",
                "description", "Recorded at Celtic Connections",
                "artist", "Breabach",
                "album", "Live"), UPLOADER_TOKEN)
                .expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        var expected = new TrackDTO(before.id(), "Knees Up (live)", "Breabach", "Live",
                "Recorded at Celtic Connections", before.format(), before.owner(), before.set(), before.performances());
        // Naming an album puts the track on it
        assertThat(updated.albumId()).isNotNull();
        // The date added stays; the duration appears whenever the waveform is built, so it is left out
        assertThat(updated.createdAt()).isEqualTo(before.createdAt());
        assertThat(updated).usingRecursiveComparison().ignoringFields("createdAt", "durationSeconds").isEqualTo(withAlbum(expected, updated.albumId()));
        assertThat(getTrack(before.id())).usingRecursiveComparison().ignoringFields("createdAt", "durationSeconds").isEqualTo(withAlbum(expected, updated.albumId()));
    }

    @Test
    void optional_metadata_omitted() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song",
                "artist", "Breabach", "album", "Frenzy of the Meeting"), KNEES_UP_MP3)
                .expectStatus().isCreated();
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Knees Up", "description", "A reel and a song"), UPLOADER_TOKEN)
                .expectStatus().isOk();

        var track = getTrack(id);
        assertThat(track.artist()).isNull();
        assertThat(track.album()).isNull();
    }

    @Test
    void audio_unchanged_after_an_edit() throws Exception {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Knees Up (live)", "description", "Live"), UPLOADER_TOKEN).expectStatus().isOk();

        var body = play(id, null).expectStatus().isOk()
                .expectBody(byte[].class).returnResult().getResponseBody();
        assertThat(body).isEqualTo(new ClassPathResource(KNEES_UP_MP3).getContentAsByteArray());
    }

    @Test
    void required_field_missing_or_blank() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("description", "A reel and a song"), UPLOADER_TOKEN).expectStatus().isBadRequest();
        edit(id, Map.of("title", "  ", "description", "A reel and a song"), UPLOADER_TOKEN).expectStatus().isBadRequest();

        assertThat(getTrack(id).title()).isEqualTo("Knees Up");
    }

    @Test
    void optional_metadata_omitted_clears_the_description_too() {
        var id = upload(Map.of("title", "Knees Up", "description", "A reel", "artist", "Breabach", "album", "Live"),
                KNEES_UP_MP3).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody().id();

        edit(id, Map.of("title", "Knees Up"), UPLOADER_TOKEN).expectStatus().isOk();
        edit(id, Map.of("title", "Knees Up", "description", " "), UPLOADER_TOKEN).expectStatus().isOk();

        var track = getTrack(id);
        assertThat(track.description()).isNull();
        assertThat(track.artist()).isNull();
        assertThat(track.album()).isNull();
    }

    @Test
    void edit_an_unknown_track() {
        edit("no-such-track", Map.of("title", "Knees Up", "description", "A reel and a song"), UPLOADER_TOKEN)
                .expectStatus().isNotFound();
    }

    // --- Requirement: Delete a track -----------------------------------------------------------

    @Test
    void owner_deletes_a_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        uploadOk("Mossy Banks", "Two reels", MOSSY_BANKS_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(listTracks()).extracting(TrackDTO::title).containsExactly("Mossy Banks");
        client.get().uri("/api/tracks/{id}", id).exchange().expectStatus().isNotFound();
    }

    @Test
    void deleted_track_can_no_longer_be_played() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, UPLOADER_TOKEN).expectStatus().isNoContent();

        play(id).expectStatus().isNotFound();
    }

    @Test
    void delete_an_unknown_track() {
        delete("no-such-track", UPLOADER_TOKEN).expectStatus().isNotFound();
    }

    // --- Requirement: Only the owner or an administrator changes a track -----------------------

    @Test
    void another_user_edits_a_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Bob's now", "description", "Mine"), BOB_TOKEN).expectStatus().isForbidden();

        assertThat(getTrack(id).title()).isEqualTo("Knees Up");
    }

    @Test
    void another_user_deletes_a_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, BOB_TOKEN).expectStatus().isForbidden();

        assertThat(listTracks()).extracting(TrackDTO::id).containsExactly(id);
        // Read the body: an unread response stays in flight and stalls the server's graceful shutdown
        play(id).expectStatus().is2xxSuccessful()
                .expectBody(byte[].class).value(body -> assertThat(body).isNotEmpty());
    }

    @Test
    void administrator_edits_someone_elses_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Knees Up (edited)", "description", "Tidied up"), TestTokens.admin())
                .expectStatus().isOk();

        var track = getTrack(id);
        assertThat(track.title()).isEqualTo("Knees Up (edited)");
        assertThat(track.owner()).isEqualTo(owner(accountOf(UPLOADER_TOKEN)));
    }

    @Test
    void administrator_deletes_someone_elses_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, TestTokens.admin()).expectStatus().isNoContent();

        assertThat(listTracks()).isEmpty();
    }

    @Test
    void unknown_track_is_not_found_for_another_user_too() {
        edit("no-such-track", Map.of("title", "Knees Up", "description", "x"), BOB_TOKEN).expectStatus().isNotFound();
        delete("no-such-track", BOB_TOKEN).expectStatus().isNotFound();
    }

    // --- Requirement: Changing a track requires authentication ---------------------------------

    @Test
    void anonymous_edit() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Anonymous", "description", "x"), null)
                .expectStatus().isUnauthorized()
                .expectHeader().doesNotExist(HttpHeaders.LOCATION);

        assertThat(getTrack(id).title()).isEqualTo("Knees Up");
    }

    @Test
    void anonymous_delete() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, null)
                .expectStatus().isUnauthorized()
                .expectHeader().doesNotExist(HttpHeaders.LOCATION);

        assertThat(listTracks()).extracting(TrackDTO::id).containsExactly(id);
    }

    private TrackDTO getTrack(String id) {
        return client.get().uri("/api/tracks/{id}", id).exchange()
                .expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
    }

    private static TrackOwner owner(AccountRef account) {
        return new TrackOwner(account.id(), account.displayName());
    }

    // --- Removed requirement: Delete all tracks -----------------------------------------------

    @Test
    void deleting_all_tracks_is_not_allowed() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        // Authenticated with a bearer token, so that the request gets past CSRF protection to the routing
        client.delete().uri("/api/tracks")
                .headers(headers -> headers.setBearerAuth(UPLOADER_TOKEN))
                .exchange().expectStatus().isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);

        assertThat(listTracks()).extracting(TrackDTO::title).containsExactly("Knees Up");
    }

    // --- Requirement: An Artist is a shared record matched by name -----------------------------

    @Test
    void first_use_creates_the_artist() {
        uploadBy("Knees Up", "Altan");

        assertThat(trackTitled("Knees Up").artist()).isEqualTo("Altan");
        assertThat(artistCount()).isEqualTo(1);
    }

    @Test
    void same_name_reuses_the_artist() {
        uploadBy("Knees Up", "Altan");
        uploadBy("Mossy Banks", "Altan");

        assertThat(listTracks()).extracting(TrackDTO::artist).containsExactly("Altan", "Altan");
        assertThat(artistCount()).isEqualTo(1);
    }

    @Test
    void name_matches_ignoring_case_and_whitespace() {
        uploadBy("Knees Up", "Altan");
        uploadBy("Mossy Banks", "  altan ");

        assertThat(trackTitled("Mossy Banks").artist()).isEqualTo("Altan");
        assertThat(artistCount()).isEqualTo(1);
    }

    @Test
    void different_names_are_different_artists() {
        uploadBy("Knees Up", "Altan");
        uploadBy("Mossy Banks", "Dervish");

        assertThat(artistCount()).isEqualTo(2);
    }

    @Test
    void blank_artist_means_no_artist() {
        uploadBy("Knees Up", "   ");
        uploadOk("Mossy Banks", "No artist at all", MOSSY_BANKS_MP3);

        assertThat(listTracks()).extracting(TrackDTO::artist).containsOnlyNulls();
        assertThat(artistCount()).isZero();
    }

    // --- Requirement: Editing a track's artist uses the shared Artist --------------------------

    @Test
    void edit_to_an_existing_artists_name() {
        uploadBy("Knees Up", "Altan");
        uploadBy("Mossy Banks", "Dervish");

        edit(trackTitled("Mossy Banks").id(), Map.of("title", "Mossy Banks", "description", "A reel", "artist", "altan"),
                UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(trackTitled("Mossy Banks").artist()).isEqualTo("Altan");
        assertThat(artistCount()).isEqualTo(2);
    }

    @Test
    void edit_to_a_new_name() {
        uploadBy("Knees Up", "Altan");

        edit(trackTitled("Knees Up").id(), Map.of("title", "Knees Up", "description", "A reel", "artist", "Dervish"),
                UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(trackTitled("Knees Up").artist()).isEqualTo("Dervish");
    }

    @Test
    void clear_the_artist() {
        uploadBy("Knees Up", "Altan");
        uploadBy("Mossy Banks", "Altan");

        edit(trackTitled("Knees Up").id(), Map.of("title", "Knees Up", "description", "A reel", "artist", " "),
                UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(trackTitled("Knees Up").artist()).isNull();
        assertThat(trackTitled("Mossy Banks").artist()).isEqualTo("Altan");
    }

    @Test
    void concurrent_first_uploads_share_one_artist() {
        var uploads = java.util.stream.IntStream.range(0, 4)
                .mapToObj(i -> java.util.concurrent.CompletableFuture.runAsync(() -> uploadBy("Track " + i, "Altan")))
                .toList();
        uploads.forEach(java.util.concurrent.CompletableFuture::join);

        assertThat(listTracks()).hasSize(4).extracting(TrackDTO::artist).containsOnly("Altan");
        assertThat(artistCount()).isEqualTo(1);
    }

    private void uploadBy(String title, String artist) {
        upload(Map.of("title", title, "description", "A reel", "artist", artist), KNEES_UP_MP3)
                .expectStatus().isCreated();
    }

    private long artistCount() {
        return count("track_artists", "TRUE");
    }

    private static TrackDTO withAlbum(TrackDTO track, String albumId) {
        return new TrackDTO(track.id(), track.title(), track.artist(), track.album(), track.description(), track.format(),
                track.owner(), track.set(), track.performances(), track.catalogue(), albumId, track.albumPosition(),
                track.sessionRecording());
    }
}
