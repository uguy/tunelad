package org.tunelad.track;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for openspec/specs/track (Review queue of Tracks the import could not complete): one test per spec scenario. */
class ReviewQueueTest extends org.tunelad.AbstractApiTest {

    @Test
    void a_track_with_no_album_is_to_review() {
        album("al");
        track("noalbum", null, "s1", false, false, 1);
        track("complete", "al", "s1", false, false, 2);

        assertThat(ids("review=true")).containsExactly("noalbum");
    }

    @Test
    void a_track_with_no_set_is_to_review() {
        album("al");
        track("noset", "al", null, false, false, 1);

        assertThat(ids("review=true")).containsExactly("noset");
    }

    @Test
    void a_session_recording_is_never_to_review() {
        track("session", null, null, true, false, 1);

        assertThat(ids("review=true")).isEmpty();
    }

    @Test
    void a_catalogue_track_is_never_to_review() {
        album("al");
        track("catalogue", "al", null, false, true, 1);

        assertThat(ids("review=true")).isEmpty();
    }

    @Test
    void completing_a_track_takes_it_out_of_the_queue() {
        album("al");
        track("t", null, "s1", false, false, 1);
        assertThat(ids("review=true")).containsExactly("t");

        db.sql("UPDATE track_tracks SET album_id = 'al' WHERE id = 't'").then().block();

        assertThat(ids("review=true")).isEmpty();
    }

    @Test
    void paging_the_queue() {
        track("a", null, null, false, false, 1);
        track("b", null, null, false, false, 2);
        track("c", null, null, false, false, 3);

        var first = page("review=true&limit=2");
        var second = page("review=true&limit=2&after=" + first.nextCursor());

        assertThat(first.items()).extracting(TrackDTO::id).containsExactly("c", "b");
        assertThat(second.items()).extracting(TrackDTO::id).containsExactly("a");
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void without_the_parameter_the_list_is_unchanged() {
        album("al");
        track("noalbum", null, null, false, false, 1);
        track("complete", "al", "s1", false, false, 2);
        track("session", null, null, true, false, 3);

        assertThat(ids("")).containsExactly("session", "complete", "noalbum");
        assertThat(ids("review=false")).containsExactly("session", "complete", "noalbum");
    }

    private java.util.List<String> ids(String query) {
        var ids = new ArrayList<String>();
        page(query).items().forEach(track -> ids.add(track.id()));
        return ids;
    }

    private TrackPage page(String query) {
        return client.get().uri("/api/tracks?" + query).exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
    }

    private void album(String id) {
        db.sql("INSERT INTO track_albums (id, version, title) VALUES ('" + id + "', 0, 'Album')").then().block();
    }

    /** A Track created {@code second} seconds after the start of 2026. */
    private void track(String id, String albumId, String setId, boolean sessionRecording, boolean catalogue, int second) {
        db.sql("INSERT INTO track_tracks (id, version, title, format, album_id, set_id, session_recording, catalogue, created_at) "
                        + "VALUES ('" + id + "', 0, '" + id + "', " + (catalogue ? "NULL" : "'MP3'") + ", "
                        + (albumId == null ? "NULL" : "'" + albumId + "'") + ", "
                        + (setId == null ? "NULL" : "'" + setId + "'") + ", " + sessionRecording + ", " + catalogue
                        + ", timestamptz '2026-01-01 10:00:00+00' + " + second + " * interval '1 second')")
                .then().block();
    }
}
