package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** {@code tunelad.enrichment.automatic=false} (the setting of the test configuration) switches the background searches off. */
class AutomaticEnrichmentOffTest extends OnRequestTest {

    @Test
    void nothing_is_searched_when_an_album_an_artist_or_a_tune_is_added() {
        STUB.trackList = java.util.List.of(TrackFinding.titled(1, "Wired"));

        var album = album("Arc", "Dervish");
        createTune("Cooley's", "reel");
        await().pollDelay(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(30))
                .until(() -> count("event_publication", "completion_date IS NULL") == 0);

        assertThat(STUB.calls).isEmpty();
        assertThat(STUB2.calls).isEmpty();
        assertThat(getAlbum(album.id()).tracks()).isEmpty();
        assertThat(count("enrichment_attempts", null)).isZero();
    }
}
