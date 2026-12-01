package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The track spec's "Add Tracks to an Album" and "Arrange the Tracks of an Album". */
class AlbumArrangeTest extends AlbumTestSupport {

    private WebTestClient.ResponseSpec add(String albumId, List<String> ids, String token) {
        return send(HttpMethod.POST, "/api/albums/{id}/tracks", Map.of("trackIds", ids), token, albumId);
    }

    private WebTestClient.ResponseSpec arrange(String albumId, Object body, String token) {
        return send(HttpMethod.PUT, "/api/albums/{id}/tracks", body, token, albumId);
    }

    private static List<String> ids(TrackDTO... tracks) {
        return java.util.Arrays.stream(tracks).map(TrackDTO::id).toList();
    }

    // --- Add Tracks to an Album ------------------------------------------------------------------

    @Test
    void append() {
        var arc = album("Arc", "Michael McGoldrick");
        var one = alices("One", "Michael McGoldrick", "Arc");
        var two = alices("Two", "Michael McGoldrick", "Arc");
        var a = alices("A", null, null);
        var b = alices("B", null, null);
        var c = alices("C", null, null);
        var live = follow();

        add(arc.id(), ids(c, a, b), UPLOADER_TOKEN).expectStatus().isNoContent();

        // The new ones last in the given order, the old ones first, positions 1 to 5
        assertThat(order(arc.id())).containsExactly(one.id(), two.id(), c.id(), a.id(), b.id());
        assertThat(positions(arc.id())).containsExactly(1, 2, 3, 4, 5);
        assertThat(getTrack(a.id()).album()).isEqualTo("Arc");
        assertThat(getTrack(a.id()).albumId()).isEqualTo(arc.id());
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", arc.id()) > 0);
    }

    @Test
    void move_from_another_album() {
        var arc = album("Arc", "Michael McGoldrick");
        var first = alices("First", "Lúnasa", "Wired");
        var moving = alices("Moving", "Lúnasa", "Wired");
        var last = alices("Last", "Lúnasa", "Wired");
        var wired = first.albumId();
        var live = follow();

        add(arc.id(), ids(moving), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(order(arc.id())).containsExactly(moving.id());
        assertThat(order(wired)).containsExactly(first.id(), last.id());
        // Wired closes the gap
        assertThat(positions(wired)).containsExactly(1, 2);
        // Each Album concerned is announced once
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "album.changed", arc.id()) > 0 && announced(live, "album.changed", wired) > 0);
        assertThat(announced(live, "album.changed", arc.id())).isEqualTo(1);
        assertThat(announced(live, "album.changed", wired)).isEqualTo(1);
    }

    @Test
    void a_track_already_on_the_album_stays_where_it_is() {
        var arc = album("Arc", "Michael McGoldrick");
        var one = alices("One", "Michael McGoldrick", "Arc");
        var two = alices("Two", "Michael McGoldrick", "Arc");
        var three = alices("Three", null, null);

        add(arc.id(), ids(one, three), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(order(arc.id())).containsExactly(one.id(), two.id(), three.id());
    }

    @Test
    void a_track_of_someone_else() {
        var arc = album("Arc", "Michael McGoldrick");
        var mine = alices("Mine", null, null);
        var bobs = upload("Bobs", null, null, BOB_TOKEN);

        add(arc.id(), ids(mine, bobs), UPLOADER_TOKEN).expectStatus().isForbidden();

        // No Track of the request moved
        assertThat(order(arc.id())).isEmpty();
        assertThat(getTrack(mine.id()).albumId()).isNull();
        assertThat(getTrack(bobs.id()).albumId()).isNull();
    }

    @Test
    void an_administrator_may_move_any_track() {
        var arc = album("Arc", "Michael McGoldrick");
        var bobs = upload("Bobs", null, null, BOB_TOKEN);

        add(arc.id(), ids(bobs), org.tunelad.TestTokens.admin()).expectStatus().isNoContent();

        assertThat(order(arc.id())).containsExactly(bobs.id());
    }

    @Test
    void add_refusals() {
        var arc = album("Arc", "Michael McGoldrick");
        var mine = alices("Mine", null, null);

        add(arc.id(), ids(mine), null).expectStatus().isUnauthorized();
        add("none", ids(mine), UPLOADER_TOKEN).expectStatus().isNotFound();
        add(arc.id(), List.of(mine.id(), "none"), UPLOADER_TOKEN).expectStatus().isNotFound();
        add(arc.id(), List.of(mine.id(), mine.id()), UPLOADER_TOKEN).expectStatus().isBadRequest();
        send(HttpMethod.POST, "/api/albums/{id}/tracks", Map.of(), UPLOADER_TOKEN, arc.id()).expectStatus().isBadRequest();
        assertThat(order(arc.id())).isEmpty();
        assertThat(getTrack(mine.id()).albumId()).isNull();
    }

    // --- Arrange the Tracks of an Album ----------------------------------------------------------

    @Test
    void reorder() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var b = alices("B", "Michael McGoldrick", "Wired");
        var c = alices("C", "Michael McGoldrick", "Wired");
        assertThat(order(wired.id())).hasSize(3);

        arrange(wired.id(), Map.of("trackIds", ids(c, a, b)), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(order(wired.id())).containsExactly(c.id(), a.id(), b.id());
        assertThat(positions(wired.id())).containsExactly(1, 2, 3);
        // And again, from places that are all set now
        arrange(wired.id(), ids(b, c, a), UPLOADER_TOKEN).expectStatus().isNoContent();
        assertThat(order(wired.id())).containsExactly(b.id(), c.id(), a.id());
        assertThat(positions(wired.id())).containsExactly(1, 2, 3);
    }

    @Test
    void anyone_may_reorder() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var b = alices("B", "Michael McGoldrick", "Wired");

        arrange(wired.id(), ids(b, a), BOB_TOKEN).expectStatus().isNoContent();

        assertThat(order(wired.id())).containsExactly(b.id(), a.id());
    }

    @Test
    void remove_a_track_with_audio() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var b = alices("B", "Michael McGoldrick", "Wired");
        var c = alices("C", "Michael McGoldrick", "Wired");

        arrange(wired.id(), ids(a, c), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(order(wired.id())).containsExactly(a.id(), c.id());
        assertThat(positions(wired.id())).containsExactly(1, 2);
        // B stays in the collection with no Album
        var kept = getTrack(b.id());
        assertThat(kept.albumId()).isNull();
        assertThat(kept.albumPosition()).isNull();
        assertThat(kept.album()).isNull();
    }

    @Test
    void remove_a_catalogue_track() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var placeholder = catalogue(wired.id(), "Not yet", 4);

        // Any account may remove a place nobody owns
        arrange(wired.id(), ids(a), BOB_TOKEN).expectStatus().isNoContent();

        assertThat(order(wired.id())).containsExactly(a.id());
        client.get().uri("/api/tracks/{id}", placeholder.id()).exchange().expectStatus().isNotFound();
    }

    @Test
    void a_track_of_someone_else_cannot_be_removed_or_added() {
        var wired = album("Wired", "Michael McGoldrick");
        var mine = alices("Mine", "Michael McGoldrick", "Wired");
        var other = alices("Other", null, null);

        // Bob may reorder but not take alice's Track off, nor add hers
        arrange(wired.id(), ids(), BOB_TOKEN).expectStatus().isForbidden();
        arrange(wired.id(), ids(mine, other), BOB_TOKEN).expectStatus().isForbidden();

        assertThat(order(wired.id())).containsExactly(mine.id());
        assertThat(getTrack(other.id()).albumId()).isNull();
    }

    @Test
    void add_and_move_in_one_request() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var b = alices("B", "Michael McGoldrick", "Wired");
        var from = alices("X", "Lúnasa", "Other");
        var stays = alices("Y", "Lúnasa", "Other");

        arrange(wired.id(), ids(b, from, a), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(order(wired.id())).containsExactly(b.id(), from.id(), a.id());
        assertThat(positions(wired.id())).containsExactly(1, 2, 3);
        assertThat(order(stays.albumId())).containsExactly(stays.id());
        assertThat(positions(stays.albumId())).containsExactly(1);
    }

    @Test
    void duplicate_id() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");
        var b = alices("B", "Michael McGoldrick", "Wired");

        arrange(wired.id(), ids(a, b, a), UPLOADER_TOKEN).expectStatus().isBadRequest();

        assertThat(order(wired.id())).containsExactly(a.id(), b.id());
    }

    @Test
    void a_track_that_exists_nowhere() {
        var wired = album("Wired", "Michael McGoldrick");
        var a = alices("A", "Michael McGoldrick", "Wired");

        arrange(wired.id(), List.of(a.id(), "none"), UPLOADER_TOKEN).expectStatus().isBadRequest();

        assertThat(order(wired.id())).containsExactly(a.id());
    }

    @Test
    void arrange_refusals() {
        var wired = album("Wired", "Michael McGoldrick");

        arrange(wired.id(), List.of(), null).expectStatus().isUnauthorized();
        arrange("none", List.of(), UPLOADER_TOKEN).expectStatus().isNotFound();
        send(HttpMethod.PUT, "/api/albums/{id}/tracks", Map.of(), UPLOADER_TOKEN, wired.id()).expectStatus().isBadRequest();
    }
}
