package org.tunelad.favourite;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.tunelad.favourite.event.FavouriteChanged;
import org.tunelad.EventRecorder;
import org.tunelad.tune.TuneSourceStubConfiguration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The events the favourite module publishes: one per change, none when nothing changed. */
@Import(TuneSourceStubConfiguration.class)
class FavouriteEventsTest extends AbstractFavouriteTest {

    @Autowired
    EventRecorder events;

    @Test
    void marking_publishes_once_and_marking_again_publishes_nothing() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var alice = accountOf(UPLOADER_TOKEN);

        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(events.favouriteChanges()).containsExactly(new FavouriteChanged(alice.id(), kneesUp.id()));
    }

    @Test
    void unmarking_publishes_once_and_unmarking_a_non_favourite_publishes_nothing() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var alice = accountOf(UPLOADER_TOKEN);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        events.clear();

        unmark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        unmark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        assertThat(events.favouriteChanges()).containsExactly(new FavouriteChanged(alice.id(), kneesUp.id()));
    }

    @Test
    void a_refused_mark_publishes_nothing() {
        mark("unknown", UPLOADER_TOKEN).expectStatus().isNotFound();

        assertThat(events.favouriteChanges()).isEmpty();
    }

    @Test
    void deleting_a_track_publishes_one_event_for_each_account_that_had_it() {
        var kneesUp = uploadOk("Knees Up", "A reel and a song", KNEES_UP_MP3);
        var alice = accountOf(UPLOADER_TOKEN);
        var bob = accountOf(BOB_TOKEN);
        mark(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();
        mark(kneesUp.id(), BOB_TOKEN).expectStatus().isNoContent();
        events.clear();

        delete(kneesUp.id(), UPLOADER_TOKEN).expectStatus().isNoContent();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(events.favouriteChanges()).containsExactlyInAnyOrder(
                new FavouriteChanged(alice.id(), kneesUp.id()), new FavouriteChanged(bob.id(), kneesUp.id())));
    }
}
