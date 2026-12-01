package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.tunelad.TestTokens;
import org.tunelad.tune.TuneDTO;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** "Enrich a Tune on request": its empty author, Reference transcription and usual key, through the whole application with stub sources. */
class TuneEnrichmentTest extends OnRequestTest {

    private static final String ABC = "X:1\nT:Cooley's\nM:4/4\nK:Edor\nEBBA|";

    private String tune(Map<String, Object> body) {
        return client.post().uri("/api/tunes").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isCreated().expectBody(TuneDTO.class).returnResult().getResponseBody().id();
    }

    private TuneDTO get(String id) {
        return client.get().uri("/api/tunes/{id}", id).exchange().expectStatus().isOk().expectBody(TuneDTO.class).returnResult().getResponseBody();
    }

    private JsonNode enriched(String id) {
        return enrich("tunes", id).expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    @Test
    void the_gaps_are_filled_each_with_its_source() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));
        STUB.tune = new TuneFinding(27, "Anon.", ABC, "Edorian");

        var result = enriched(id);

        var stored = get(id);
        assertThat(stored.author()).isEqualTo("Anon.");
        assertThat(stored.abc()).isEqualTo(ABC);
        assertThat(stored.key()).isEqualTo("Edorian");
        assertThat(result.path("tune").path("id").asText()).isEqualTo(id);
        assertThat(result.path("filled")).extracting(JsonNode::asText).containsExactlyInAnyOrder("author", "abc", "key");
        assertThat(result.path("sources").path("key").asText()).isEqualTo("stub");
        assertThat(result.path("unreachable")).isEmpty();
        assertThat(STUB.calls).containsExactly("tune null/Cooley's/REEL");
    }

    @Test
    void a_tune_with_a_thesession_id_is_asked_by_it() {
        var imported = client.post().uri("/api/tunes/import").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("id", 27)).exchange().expectStatus().isCreated().expectBody(TuneDTO.class).returnResult().getResponseBody();
        STUB.tune = new TuneFinding(27, null, null, "Edorian");

        enriched(imported.id());

        assertThat(STUB.calls).contains("tune 27/Cooley's/REEL");
    }

    @Test
    void the_key_comes_from_another_source_when_the_first_does_not_know_the_tune() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));
        STUB2.key = "Edorian";

        var result = enriched(id);

        assertThat(get(id).key()).isEqualTo("Edorian");
        assertThat(result.path("filled")).extracting(JsonNode::asText).containsExactly("key");
        assertThat(result.path("sources").path("key").asText()).isEqualTo("stub2");
        assertThat(STUB2.calls).containsExactly("tune null/Cooley's/REEL", "key Cooley's/REEL");
    }

    @Test
    void a_tune_no_source_knows_or_that_is_ambiguous_is_left_alone() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));

        var result = enriched(id);

        assertThat(result.path("filled")).isEmpty();
        assertThat(get(id).author()).isNull();
        assertThat(get(id).abc()).isNull();
        assertThat(get(id).key()).isNull();
    }

    @Test
    void declared_values_are_kept_and_not_listed() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel", "author", "alice's choice"));
        STUB.tune = new TuneFinding(27, "Someone Else", ABC, null);

        var result = enriched(id);

        assertThat(get(id).author()).isEqualTo("alice's choice");
        assertThat(result.path("filled")).extracting(JsonNode::asText).containsExactly("abc");
    }

    @Test
    void a_tune_with_nothing_missing_asks_no_source() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel", "author", "Trad.", "abc", ABC, "key", "Edorian"));

        enriched(id);

        assertThat(STUB.calls).isEmpty();
        assertThat(STUB2.calls).isEmpty();
    }

    @Test
    void a_source_that_is_down_is_reported() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));
        STUB.unreachable.set(true);
        STUB2.tune = new TuneFinding(27, null, ABC, null);

        var result = enriched(id);

        assertThat(result.path("unreachable")).extracting(JsonNode::asText).contains("stub");
        assertThat(get(id).abc()).isEqualTo(ABC);
    }

    @Test
    void unknown_and_unauthenticated_requests_are_refused() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));

        enrich("tunes", "unknown").expectStatus().isNotFound();
        enrich("tunes", id, null).expectStatus().isUnauthorized();
    }

    @Test
    void a_second_request_while_one_runs_is_a_conflict() {
        var id = tune(Map.of("name", "Cooley's", "danceType", "reel"));
        STUB.delay = Duration.ofSeconds(1);
        var first = reactor.core.publisher.Mono.fromRunnable(() -> enrich("tunes", id).expectStatus().isOk())
                .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()).toFuture();
        await().pollDelay(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> true);

        enrich("tunes", id, TestTokens.bearer("bob", "Bob Smith")).expectStatus().isEqualTo(409);

        await().atMost(Duration.ofSeconds(10)).until(first::isDone);
    }

    @Test
    void musicbrainz_is_never_asked_for_tune_details() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MusicBrainzSource.class.getDeclaredMethod("findTune", Integer.class, String.class, org.tunelad.tune.DanceType.class))
                .isInstanceOf(NoSuchMethodException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MusicBrainzSource.class.getDeclaredMethod("findKey", String.class, org.tunelad.tune.DanceType.class))
                .isInstanceOf(NoSuchMethodException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> MusicBrainzSource.class.getDeclaredMethod("findTunes", String.class, String.class, int.class))
                .isInstanceOf(NoSuchMethodException.class);
    }
}
