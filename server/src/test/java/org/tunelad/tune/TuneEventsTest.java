package org.tunelad.tune;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.EventRecorder;
import org.tunelad.tune.event.TuneChanged;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Events the tune module publishes, recorded by a plain listener (see TrackEventsTest for why). */
@Import(TuneSourceStubConfiguration.class)
class TuneEventsTest extends AbstractApiTest {

    @Autowired
    EventRecorder events;

    @Test
    void creating_a_tune_publishes_tune_changed_once_with_its_id() {
        var tune = post("/api/tunes", Map.of("name", "The Kesh", "danceType", "jig")).expectStatus().isCreated()
                .expectBody(TuneDTO.class).returnResult().getResponseBody();

        assertThat(events.tuneChanges()).containsExactly(new TuneChanged(tune.id()));
    }

    @Test
    void importing_a_tune_publishes_tune_changed_only_when_it_is_created() {
        var tune = post("/api/tunes/import", Map.of("id", 27)).expectStatus().isCreated()
                .expectBody(TuneDTO.class).returnResult().getResponseBody();
        post("/api/tunes/import", Map.of("id", 27)).expectStatus().isOk();

        assertThat(events.tuneChanges()).containsExactly(new TuneChanged(tune.id()));
    }

    @Test
    void refused_creations_publish_nothing() {
        post("/api/tunes", Map.of("name", " ", "danceType", "jig")).expectStatus().isBadRequest();
        post("/api/tunes/import", Map.of("id", 0)).expectStatus().isNotFound();

        assertThat(events.tuneChanges()).isEmpty();
    }

    private WebTestClient.ResponseSpec post(String uri, Map<String, ?> body) {
        return client.post().uri(uri).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange();
    }
}
