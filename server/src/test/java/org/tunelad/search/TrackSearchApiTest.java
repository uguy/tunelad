package org.tunelad.search;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackPage;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Tests for openspec/specs/search: one test per spec scenario, named after it.
 * <p>
 * Search is served from the search module's read model, which catches up with uploads shortly after they
 * complete. Uploads made to set up a scenario therefore wait until the track is searchable.
 */
class TrackSearchApiTest extends AbstractApiTest {

    // --- Requirement: Search tracks by words in title or description --------------------------

    @Test
    void match_on_a_title_word() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("knees"))).containsExactly("Knees Up");
    }

    @Test
    void match_on_a_description_word() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("breabach"))).containsExactly("Knees Up");
    }

    @Test
    void case_insensitive_match() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("KNEES"))).containsExactly("Knees Up");
    }

    @Test
    void any_query_word_matches() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("knees mossy"))).containsExactlyInAnyOrder("Knees Up", "Mossy Banks");
    }

    // --- Requirement: Match whole words, including word variants ------------------------------

    @Test
    void word_variant_matches() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("knee"))).containsExactly("Knees Up");
    }

    @Test
    void partial_word_does_not_match() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("kne"))).doesNotContain("Knees Up");
    }

    // --- Requirement: Order search results by relevance ---------------------------------------

    @Test
    void better_match_first() {
        // Uploaded first, so insertion order alone would put it first.
        uploadSearchable("Mossy Banks", "Two reels played on the flute", MOSSY_BANKS_MP3);
        uploadSearchable("Fiddle Jig", "A lively fiddle jig for the fiddle", KNEES_UP_MP3);

        // "Fiddle Jig" matches "fiddle" and "jig" in its title and again in its description;
        // "Mossy Banks" matches only "flute", once, in its description.
        assertThat(titles(search("fiddle jig flute"))).containsExactly("Fiddle Jig", "Mossy Banks");
    }

    // --- Requirement: Blank query returns every track -----------------------------------------

    @Test
    void empty_query() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search(""))).containsExactlyInAnyOrder("Knees Up", "Mossy Banks");
    }

    @Test
    void whitespace_only_query() {
        uploadKneesUpAndMossyBanks();

        assertThat(titles(search("   "))).containsExactlyInAnyOrder("Knees Up", "Mossy Banks");
    }

    // --- Requirement: No match returns an empty result ----------------------------------------

    @Test
    void unmatched_word() {
        uploadKneesUpAndMossyBanks();

        client.get().uri(b -> b.path("/api/tracks/search").queryParam("q", "{q}").build("bagpipes"))
                .exchange()
                .expectStatus().isOk()
                .expectBody().json("{\"items\":[],\"nextCursor\":null}");
    }

    // --- Requirement: Uploaded tracks become searchable shortly after upload --------------------

    @Test
    void new_track_found_after_a_short_delay() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        await().atMost(SEARCHABLE_WITHIN).untilAsserted(() ->
                assertThat(titles(search("knees"))).contains("Knees Up"));
    }

    @Test
    void searchable_track_has_the_track_list_fields() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song",
                "artist", "Breabach", "album", "Frenzy of the Meeting"), KNEES_UP_MP3)
                .expectStatus().isCreated();

        await().atMost(SEARCHABLE_WITHIN).until(() -> !search("knees").isEmpty());
        var listed = trackTitled("Knees Up");
        assertThat(listed.owner()).isNotNull();
        // Records compare every field: id, title, description, artist, album, format and owner
        // Search results do not carry the Set and Performances (out of scope of the track-set change): absent, so null
        assertThat(search("knees")).containsExactly(withoutSet(listed));
    }

    // --- Requirement: Edits and deletions reach search shortly after ----------------------------

    @Test
    void edited_track_found_by_its_new_title() {
        uploadSearchable("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Hornpipe Set", "description", "A reel and a song"), UPLOADER_TOKEN)
                .expectStatus().isOk();

        await().atMost(SEARCHABLE_WITHIN).untilAsserted(() -> {
            assertThat(search("hornpipe")).extracting(TrackDTO::id, TrackDTO::title)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(id, "Hornpipe Set"));
            assertThat(search("knees")).isEmpty();
        });
    }

    @Test
    void edited_track_has_the_track_list_fields() {
        uploadSearchable("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Hornpipe Set", "description", "Two hornpipes", "artist", "Breabach",
                "album", "Frenzy of the Meeting"), UPLOADER_TOKEN)
                .expectStatus().isOk();

        await().atMost(SEARCHABLE_WITHIN).until(() -> !search("hornpipe").isEmpty());
        // Records compare every field: id, title, description, artist, album, format and owner
        assertThat(search("hornpipe")).containsExactly(withoutSet(trackTitled("Hornpipe Set")));
    }

    @Test
    void deleted_track_disappears_from_search() {
        uploadKneesUpAndMossyBanks();

        delete(trackTitled("Knees Up").id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        await().atMost(SEARCHABLE_WITHIN).untilAsserted(() ->
                assertThat(titles(search(""))).containsExactly("Mossy Banks"));
    }

    // --- Requirement: Search without logging in ------------------------------------------------

    @Test
    void anonymous_search() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        await().atMost(SEARCHABLE_WITHIN).until(() -> !search("knees").isEmpty());

        // No session or token
        client.get().uri("/api/tracks/search?q={q}", "knees").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).value(body -> assertThat(body).contains("Knees Up"));
    }

    @Test
    void artist_of_a_searchable_track_is_the_shared_artists_name() {
        upload(Map.of("title", "Knees Up", "description", "A reel", "artist", "Altan"), KNEES_UP_MP3)
                .expectStatus().isCreated();
        upload(Map.of("title", "Mossy Banks", "description", "Two reels", "artist", " altan"), MOSSY_BANKS_MP3)
                .expectStatus().isCreated();

        await().atMost(SEARCHABLE_WITHIN).until(() -> search("").size() == 2);
        assertThat(search("")).extracting(TrackDTO::artist).containsExactly("Altan", "Altan");
    }

    // --- helpers -----------------------------------------------------------------------------

    /** How soon an uploaded track must be searchable, per the spec. */
    private static final Duration SEARCHABLE_WITHIN = Duration.ofSeconds(5);

    /** Uploads a track and waits until search returns it. */
    private void uploadSearchable(String title, String description, String fixture) {
        uploadOk(title, description, fixture);
        await().atMost(SEARCHABLE_WITHIN).until(() -> titles(search("")).contains(title));
    }

    private void uploadKneesUpAndMossyBanks() {
        uploadSearchable("Knees Up", "A reel and a song from the Frenzy of the Meeting album by Breabach", KNEES_UP_MP3);
        uploadSearchable("Mossy Banks", "Two reels played on the flute", MOSSY_BANKS_MP3);
    }

    private List<TrackDTO> search(String q) {
        return searchPage(q, "").items();
    }

    private TrackPage searchPage(String q, String more) {
        return client.get().uri(b -> b.path("/api/tracks/search").query("q={q}" + more).build(q))
                .exchange()
                .expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
    }

    // --- Requirement: paging ------------------------------------------------------------------

    @Test
    void ranked_results_over_several_pages() {
        indexTracks(120, "reel");

        var ids = new java.util.ArrayList<String>();
        var pages = 0;
        String after = null;
        do {
            var page = searchPage("reel", "&after=" + (after == null ? "" : after));
            page.items().forEach(track -> ids.add(track.id()));
            after = page.nextCursor();
            pages++;
        } while (after != null);

        assertThat(pages).isEqualTo(3);
        assertThat(ids).hasSize(120).doesNotHaveDuplicates();
    }

    @Test
    void ranked_page_size_is_honoured() {
        indexTracks(5, "reel");

        var first = searchPage("reel", "&limit=2");
        var last = searchPage("reel", "&limit=2&after=" + searchPage("reel", "&limit=2&after=" + first.nextCursor()).nextCursor());

        assertThat(first.items()).hasSize(2);
        assertThat(first.nextCursor()).isNotNull();
        assertThat(last.items()).hasSize(1);
        assertThat(last.nextCursor()).isNull();
    }

    @Test
    void blank_query_over_several_pages() {
        indexTracks(120, "jig");

        var titles = new java.util.ArrayList<String>();
        String after = null;
        do {
            var page = searchPage("", "&after=" + (after == null ? "" : after));
            page.items().forEach(track -> titles.add(track.title()));
            after = page.nextCursor();
        } while (after != null);

        assertThat(titles).hasSize(120).doesNotHaveDuplicates();
        assertThat(titles.getFirst()).isEqualTo("Tune 119 jig");
        assertThat(titles.getLast()).isEqualTo("Tune 000 jig");
    }

    @Test
    void blank_query_with_tracks_created_in_the_same_instant() {
        db.sql("INSERT INTO search_tracks (id, title, created_at) SELECT 'id-' || n, 'Same ' || n, timestamptz '2026-01-01 10:00:00+00' FROM generate_series(1, 3) n")
                .then().block();

        var ids = new java.util.ArrayList<String>();
        String after = null;
        do {
            var page = searchPage("", "&limit=2&after=" + (after == null ? "" : after));
            page.items().forEach(track -> ids.add(track.id()));
            after = page.nextCursor();
        } while (after != null);

        assertThat(ids).containsExactly("id-3", "id-2", "id-1");
    }

    @Test
    void the_creation_time_comes_from_the_track() {
        uploadSearchable("Knees Up", "A reel", KNEES_UP_MP3);
        var created = db.sql("SELECT t.created_at = s.created_at AS same FROM track_tracks t JOIN search_tracks s ON s.id = t.id")
                .map(row -> row.get("same", Boolean.class)).one().block();

        assertThat(created).isTrue();
    }

    @Test
    void a_cursor_of_the_other_kind_is_refused() {
        indexTracks(3, "reel");
        var ranked = searchPage("reel", "&limit=1").nextCursor();
        var blank = searchPage("", "&limit=1").nextCursor();

        client.get().uri("/api/tracks/search?q=&after=" + ranked).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/tracks/search?q=reel&after=" + blank).exchange().expectStatus().isBadRequest();
    }

    @Test
    void invalid_paging_parameters() {
        for (var query : List.of("limit=0", "limit=101", "after=garbage", "after=" + java.util.Base64.getUrlEncoder().encodeToString("x".getBytes()))) {
            client.get().uri("/api/tracks/search?q=reel&" + query).exchange().expectStatus().isBadRequest();
            client.get().uri("/api/tracks/search?q=&" + query).exchange().expectStatus().isBadRequest();
        }
    }

    /** Search tracks "Tune 000 reel", "Tune 001 reel", ... each created a second after the previous. */
    private void indexTracks(int count, String word) {
        db.sql("INSERT INTO search_tracks (id, title, created_at) SELECT 'id-' || lpad(n::text, 3, '0'), 'Tune ' || lpad(n::text, 3, '0') || ' ' || '" + word
                        + "', timestamptz '2026-01-01 10:00:00+00' + n * interval '1 second' FROM generate_series(0, " + (count - 1) + ") n")
                .then().block();
    }

    private static List<String> titles(List<TrackDTO> tracks) {
        return tracks.stream().map(TrackDTO::title).toList();
    }

    private static TrackDTO withoutSet(TrackDTO track) {
        return new TrackDTO(track.id(), track.title(), track.artist(), track.album(), track.description(), track.format(),
                track.owner(), null, null, track.catalogue(), track.albumId(), track.albumPosition(), track.sessionRecording());
    }
}
