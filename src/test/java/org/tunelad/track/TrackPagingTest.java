package org.tunelad.track;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for paging in openspec/specs/track (List tracks): one test per spec scenario, named after it. */
class TrackPagingTest extends org.tunelad.AbstractApiTest {

    @Test
    void first_page() {
        insertTracks(120);

        var page = page("");

        assertThat(page.items()).hasSize(50);
        assertThat(page.items().getFirst().title()).isEqualTo("Track 119");
        assertThat(page.nextCursor()).isNotNull();
    }

    @Test
    void following_the_cursor() {
        insertTracks(120);

        var titles = new ArrayList<String>();
        var pages = 0;
        String after = null;
        do {
            var page = page(after == null ? "" : "after=" + after);
            page.items().forEach(track -> titles.add(track.title()));
            after = page.nextCursor();
            pages++;
        } while (after != null);

        assertThat(pages).isEqualTo(3);
        assertThat(titles).hasSize(120).doesNotHaveDuplicates();
        assertThat(titles.getFirst()).isEqualTo("Track 119");
        assertThat(titles.getLast()).isEqualTo("Track 000");
    }

    @Test
    void last_page_has_no_cursor() {
        insertTracks(50);

        assertThat(page("limit=50").nextCursor()).isNull();
    }

    @Test
    void tracks_created_in_the_same_instant() {
        db.sql("INSERT INTO track_tracks (id, version, title, format, created_at) "
                        + "SELECT 'id-' || n, 0, 'Same ' || n, 'MP3', timestamptz '2026-01-01 10:00:00+00' FROM generate_series(1, 3) n")
                .then().block();

        var ids = new ArrayList<String>();
        String after = null;
        do {
            var page = page("limit=2" + (after == null ? "" : "&after=" + after));
            page.items().forEach(track -> ids.add(track.id()));
            after = page.nextCursor();
        } while (after != null);

        assertThat(ids).containsExactly("id-3", "id-2", "id-1");
    }

    @Test
    void a_track_added_between_two_pages() {
        insertTracks(3);
        var first = page("limit=2");

        db.sql("INSERT INTO track_tracks (id, version, title, format) VALUES ('newest', 0, 'Newest', 'MP3')").then().block();
        var second = page("limit=2&after=" + first.nextCursor());

        assertThat(second.items()).extracting(TrackDTO::id).doesNotContainAnyElementsOf(first.items().stream().map(TrackDTO::id).toList());
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void invalid_paging_parameters() {
        for (var query : List.of("limit=0", "limit=101", "after=garbage",
                "after=" + java.util.Base64.getUrlEncoder().encodeToString("x".getBytes()))) {
            client.get().uri("/api/tracks?" + query).exchange().expectStatus().isBadRequest();
        }
    }

    private TrackPage page(String query) {
        return client.get().uri("/api/tracks?" + query).exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
    }

    /** Tracks "Track 000", "Track 001", ... each created a second after the previous. */
    private void insertTracks(int count) {
        db.sql("INSERT INTO track_tracks (id, version, title, format, created_at) "
                        + "SELECT 'id-' || lpad(n::text, 3, '0'), 0, 'Track ' || lpad(n::text, 3, '0'), 'MP3', "
                        + "timestamptz '2026-01-01 10:00:00+00' + n * interval '1 second' FROM generate_series(0, " + (count - 1) + ") n")
                .then().block();
    }
}
