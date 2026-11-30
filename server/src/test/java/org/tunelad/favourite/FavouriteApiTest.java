package org.tunelad.favourite;

import org.junit.jupiter.api.Test;

import org.tunelad.track.TrackDTO;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Tests for openspec/specs/favourite (the API): one test per spec scenario, named after it. */
class FavouriteApiTest extends AbstractFavouriteTest {

    // --- Requirement: Mark and unmark a favourite track ---------------------------------------

    @Test
    void mark_a_favourite() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(favourites(UPLOADER_TOKEN)).containsExactly(kneesUp);
    }

    @Test
    void marking_twice_changes_nothing() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(favourites(UPLOADER_TOKEN)).containsExactly(kneesUp);
    }

    @Test
    void unmark_a_favourite() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        unmark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(favourites(UPLOADER_TOKEN)).isEmpty();
    }

    @Test
    void unmarking_a_track_that_is_not_a_favourite() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        unmark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
    }

    @Test
    void unknown_track() {
        mark("unknown", UPLOADER_TOKEN).expectStatus().isNotFound();

        assertThat(count("favourite_favourites", null)).isZero();
    }

    @Test
    void anonymous_request() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);

        mark(kneesUp.id(), null).expectStatus().isUnauthorized();
        unmark(kneesUp.id(), null).expectStatus().isUnauthorized();

        assertThat(count("favourite_favourites", null)).isZero();
    }

    @Test
    void favourites_are_private() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(favourites(BOB_TOKEN)).isEmpty();
    }

    // --- Requirement: List my favourite tracks ------------------------------------------------

    @Test
    void most_recent_first() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var mossyBanks = uploadOk("Mossy Banks", "A set of tunes", MOSSY_BANKS_MP3);

        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        mark(mossyBanks.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(favourites(UPLOADER_TOKEN)).containsExactly(mossyBanks, kneesUp);
    }

    @Test
    void no_favourites() {
        assertThat(favourites(BOB_TOKEN)).isEmpty();
    }

    @Test
    void anonymous_list_is_unauthorized_and_not_a_redirect() {
        client.get().uri("/api/me/favourites").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().doesNotExist("Location");
    }

    // --- Requirement: List my favourite tracks, paged -----------------------------------------

    @Test
    void pages_in_marking_order() {
        var alice = accountOf(UPLOADER_TOKEN).id();
        insertTracks(120);
        markDirectly(alice, 120, "timestamptz '2026-01-01 10:00:00+00' + n * interval '1 second'");

        var titles = new ArrayList<String>();
        var pages = 0;
        String after = null;
        do {
            var page = favouritesPage(UPLOADER_TOKEN, after == null ? "" : "after=" + after);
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
    void marked_in_the_same_instant() {
        var alice = accountOf(UPLOADER_TOKEN).id();
        insertTracks(3);
        markDirectly(alice, 3, "timestamptz '2026-01-01 10:00:00+00'");

        var ids = new ArrayList<String>();
        String after = null;
        do {
            var page = favouritesPage(UPLOADER_TOKEN, "limit=1" + (after == null ? "" : "&after=" + after));
            page.items().forEach(track -> ids.add(track.id()));
            after = page.nextCursor();
        } while (after != null);

        assertThat(ids).containsExactlyInAnyOrder("id-000", "id-001", "id-002");
    }

    @Test
    void a_deleted_track_is_left_out_of_its_page() {
        var alice = accountOf(UPLOADER_TOKEN).id();
        insertTracks(3);
        markDirectly(alice, 3, "timestamptz '2026-01-01 10:00:00+00' + n * interval '1 second'");
        db.sql("DELETE FROM track_tracks WHERE id = 'id-001'").then().block();

        var first = favouritesPage(UPLOADER_TOKEN, "limit=2");
        var second = favouritesPage(UPLOADER_TOKEN, "limit=2&after=" + first.nextCursor());

        // the page of id-002 and id-001 holds one track, and the next page still follows
        assertThat(first.items()).extracting(TrackDTO::id).containsExactly("id-002");
        assertThat(first.nextCursor()).isNotNull();
        assertThat(second.items()).extracting(TrackDTO::id).containsExactly("id-000");
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void invalid_paging_parameters() {
        for (var query : List.of("limit=0", "limit=101", "after=garbage", "after=" + java.util.Base64.getUrlEncoder().encodeToString("x".getBytes()))) {
            client.get().uri("/api/me/favourites?" + query).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).exchange()
                    .expectStatus().isBadRequest();
        }
    }

    // --- Requirement: List my favourite ids ---------------------------------------------------

    @Test
    void ids_of_all_favourites() {
        var alice = accountOf(UPLOADER_TOKEN).id();
        insertTracks(120);
        markDirectly(alice, 120, "timestamptz '2026-01-01 10:00:00+00' + n * interval '1 second'");

        var ids = client.get().uri("/api/me/favourites/ids").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).exchange()
                .expectStatus().isOk().expectBody(String[].class).returnResult().getResponseBody();

        assertThat(List.of(ids)).hasSize(120).doesNotHaveDuplicates().contains("id-000", "id-119");
    }

    @Test
    void ids_of_none() {
        client.get().uri("/api/me/favourites/ids").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
                .expectStatus().isOk().expectBody().json("[]");
    }

    @Test
    void anonymous_ids_request() {
        client.get().uri("/api/me/favourites/ids").exchange().expectStatus().isUnauthorized();
    }

    private void insertTracks(int count) {
        db.sql("INSERT INTO track_tracks (id, version, title, format) SELECT 'id-' || lpad(n::text, 3, '0'), 0, 'Track ' || lpad(n::text, 3, '0'), 'MP3' "
                + "FROM generate_series(0, " + (count - 1) + ") n").then().block();
    }

    /** Marks the tracks "id-000", ... for the account, at the time the expression gives for each n. */
    private void markDirectly(String accountId, int count, String createdAt) {
        db.sql("INSERT INTO favourite_favourites (account_id, track_id, created_at) SELECT '" + accountId + "', 'id-' || lpad(n::text, 3, '0'), " + createdAt
                + " FROM generate_series(0, " + (count - 1) + ") n").then().block();
    }

    // --- Requirement: A deleted track leaves every favourites list ----------------------------

    @Test
    void track_deleted() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var mossyBanks = uploadOk("Mossy Banks", "A set of tunes", MOSSY_BANKS_MP3);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        mark(kneesUp.id(), BOB_TOKEN).expectStatus().isNoContent();
        mark(mossyBanks.id(), BOB_TOKEN).expectStatus().isNoContent();

        delete(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        // The cleanup runs after the deletion committed, on another thread
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(favourites(UPLOADER_TOKEN)).isEmpty();
            assertThat(favourites(BOB_TOKEN)).containsExactly(mossyBanks);
            assertThat(count("favourite_favourites", "track_id = '" + kneesUp.id() + "'")).isZero();
        });
    }
}
