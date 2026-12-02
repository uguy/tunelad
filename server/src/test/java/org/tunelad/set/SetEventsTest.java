package org.tunelad.set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.EventRecorder;
import org.tunelad.set.event.SetChanged;
import org.tunelad.tune.TuneSourceStubConfiguration;
import org.tunelad.tune.TuneDTO;

import java.util.Map;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Events the set module publishes, recorded by a plain listener (see TrackEventsTest for why). */
@Import(TuneSourceStubConfiguration.class)
class SetEventsTest extends AbstractApiTest {

    @Autowired
    EventRecorder events;

    @Test
    void creating_a_set_publishes_set_changed_once_with_its_id() {
        var tunes = List.of(tune("Cooley's", "reel"), tune("The Kesh", "jig"));

        var set = post(tunes).expectStatus().isCreated().expectBody(SetDTO.class).returnResult().getResponseBody();

        assertThat(events.setChanges()).containsExactly(new SetChanged(set.id()));
    }

    @Test
    void finding_an_existing_set_or_a_refused_list_publishes_nothing() {
        var tunes = List.of(tune("Cooley's", "reel"));
        post(tunes).expectStatus().isCreated();
        events.clear();

        post(tunes).expectStatus().isOk();
        post(List.of()).expectStatus().isBadRequest();

        assertThat(events.setChanges()).isEmpty();
    }

    String tune(String name, String danceType) {
        return client.post().uri("/api/tunes").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("name", name, "danceType", danceType))
                .exchange().expectStatus().isCreated().expectBody(TuneDTO.class).returnResult().getResponseBody().id();
    }

    WebTestClient.ResponseSpec post(List<String> tuneIds) {
        return client.post().uri("/api/sets").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("tuneIds", tuneIds)).exchange();
    }
}
