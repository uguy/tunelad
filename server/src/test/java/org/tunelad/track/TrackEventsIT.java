package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;
import org.tunelad.EventRecorder;
import org.tunelad.TestTokens;
import org.tunelad.track.event.NewTrackSaved;
import org.tunelad.track.event.TrackDeleted;
import org.tunelad.track.event.TrackUpdated;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Events the track module publishes. Recorded by a plain listener: events are published from the reactive chain
 * on another thread than the test's, which thread-bound recorders (Spring's {@code ApplicationEvents}, Modulith's
 * {@code PublishedEvents}) do not see.
 */
class TrackEventsIT extends AbstractApiTest {

    @Autowired
    EventRecorder events;

    @Test
    void upload_publishes_new_track_saved_once_with_the_stored_track() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song",
                "artist", "Breabach", "album", "Frenzy of the Meeting"), KNEES_UP_MP3)
                .expectStatus().isCreated();

        // Published within the upload, so recorded by the time the response arrives.
        assertThat(events.newTracksSaved()).extracting(NewTrackSaved::track).containsExactly(trackTitled("Knees Up"));
    }

    @Test
    void the_published_track_carries_its_creation_time_for_the_search_index() {
        upload(Map.of("title", "Knees Up", "description", "A reel and a song"), KNEES_UP_MP3).expectStatus().isCreated();

        assertThat(events.newTracksSaved()).singleElement().satisfies(event ->
                assertThat(event.track().createdAt()).isNotNull().isEqualTo(trackTitled("Knees Up").createdAt()));
    }

    @Test
    void edit_publishes_track_updated_once_with_the_updated_track() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        edit(id, Map.of("title", "Knees Up (live)", "description", "Live"), UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(events.tracksUpdated()).extracting(TrackUpdated::track).containsExactly(trackTitled("Knees Up (live)"));
    }

    @Test
    void delete_publishes_track_deleted_once_with_its_id() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();

        delete(id, UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(events.tracksDeleted()).extracting(TrackDeleted::trackId).containsExactly(id);
    }

    @Test
    void refused_or_unknown_changes_publish_nothing() {
        uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var id = trackTitled("Knees Up").id();
        var bob = TestTokens.bearer("bob", "Bob Smith");

        edit(id, Map.of("title", "Bob's", "description", "x"), bob).expectStatus().isForbidden();
        delete(id, bob).expectStatus().isForbidden();
        edit("no-such-track", Map.of("title", "x", "description", "x"), UPLOADER_TOKEN).expectStatus().isNotFound();
        delete("no-such-track", UPLOADER_TOKEN).expectStatus().isNotFound();

        assertThat(events.tracksUpdated()).isEmpty();
        assertThat(events.tracksDeleted()).isEmpty();
    }
}
