package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.tunelad.TestTokens;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * "Enrich an Artist on request", "An Artist has a short bio" and "A bio is generated when none is found", through the whole
 * application with stub sources.
 */
class ArtistEnrichmentIT extends OnRequestIT {

    private static final ArtistBio WIKIPEDIA = new ArtistBio("Altan are an Irish folk band formed in 1987.",
            URI.create("https://en.wikipedia.org/wiki/Altan_(band)"));

    private String artist(String name) {
        return album("Any", name).artistId();
    }

    private JsonNode enriched(String id) {
        return enrich("artists", id).expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
    }

    private void put(String uri, Object body, Object... vars) {
        client.put().uri(uri, vars).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isOk();
    }

    private static ArtistFinding altan() {
        return new ArtistFinding(ArtistKind.BAND, List.of("Mairéad Ní Mhaonaigh", "Ciaran Tourish"), "Donegal", 1987, List.of(),
                URI.create("https://altan.example.org"), null,
                Map.of("Ciaran Tourish", new ArtistFinding.MemberYears(2003, 2008)), null);
    }

    // --- Enrich an Artist on request ---------------------------------------------------------------------------------

    @Test
    void the_gaps_are_filled_each_marked_with_its_source() {
        var id = artist("Altan");
        STUB.artist = altan();

        var result = enriched(id);

        var stored = getArtist(id);
        assertThat(stored.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(stored.origin()).isEqualTo("Donegal");
        assertThat(stored.activeSince()).isEqualTo(1987);
        assertThat(stored.website()).isEqualTo("https://altan.example.org");
        assertThat(stored.kindSource()).isEqualTo("stub1");
        assertThat(stored.detailSources()).containsEntry("origin", "stub1").containsEntry("activeSince", "stub1").containsEntry("website", "stub1");
        assertThat(stored.members()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .contains(org.assertj.core.groups.Tuple.tuple("Ciaran Tourish", 2003, 2008));
        assertThat(result.path("artist").path("id").asText()).isEqualTo(id);
        assertThat(result.path("filled")).extracting(JsonNode::asText).contains("kind", "members", "origin", "activeSince", "website");
        assertThat(result.path("unreachable")).isEmpty();
    }

    @Test
    void declared_details_are_kept_and_not_listed() {
        var id = artist("Altan");
        put("/api/artists/{id}/profile", Map.of("origin", "Gweedore"), id);
        STUB.artist = altan();

        var result = enriched(id);

        assertThat(getArtist(id).origin()).isEqualTo("Gweedore");
        assertThat(getArtist(id).detailSources()).containsEntry("origin", "declared");
        assertThat(result.path("filled")).extracting(JsonNode::asText).doesNotContain("origin").contains("activeSince");
    }

    @Test
    void a_photo_is_copied_into_the_app() {
        var id = artist("Altan");
        STUB.artist = new ArtistFinding(null, List.of(), null, null, List.of(), null, image("altan"), Map.of(), null);

        var result = enriched(id);

        var stored = getArtist(id);
        assertThat(stored.photoUrl()).isEqualTo("/api/artists/" + id + "/photo");
        assertThat(stored.detailSources()).containsEntry("photo", "stub1");
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(PNG);
        assertThat(result.path("filled")).extracting(JsonNode::asText).contains("photo");
    }

    @Test
    void a_photo_that_is_not_an_image_is_left_out() {
        var id = artist("Altan");
        STUB.artist = new ArtistFinding(null, List.of(), "Donegal", null, List.of(), null, URI.create("http://localhost:1/none.png"), Map.of(), null);

        enriched(id);

        assertThat(getArtist(id).photoUrl()).isNull();
        assertThat(getArtist(id).origin()).isEqualTo("Donegal");
    }

    @Test
    void nothing_found_leaves_the_artist_unchanged() {
        var id = artist("Altan");
        var before = getArtist(id);

        var result = enriched(id);

        assertThat(result.path("filled")).isEmpty();
        assertThat(getArtist(id)).isEqualTo(before);
        assertThat(getArtist(id).bio()).isNull();
    }

    @Test
    void a_source_that_is_down_is_reported_and_the_next_is_asked() {
        var id = artist("Altan");
        STUB.unreachable.set(true);
        STUB2.artist = altan();

        var result = enriched(id);

        assertThat(result.path("unreachable")).extracting(JsonNode::asText).contains("stub1");
        assertThat(getArtist(id).origin()).isEqualTo("Donegal");
        assertThat(getArtist(id).detailSources()).containsEntry("origin", "stub2");
    }

    @Test
    void unknown_unauthenticated_and_running_requests_are_refused() {
        var id = artist("Altan");

        enrich("artists", "unknown").expectStatus().isNotFound();
        enrich("artists", id, null).expectStatus().isUnauthorized();

        STUB.delay = Duration.ofSeconds(1);
        var first = reactor.core.publisher.Mono.fromRunnable(() -> enrich("artists", id).expectStatus().isOk())
                .subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic()).toFuture();
        await().pollDelay(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> true);
        enrich("artists", id, TestTokens.bearer("bob", "Bob Smith")).expectStatus().isEqualTo(409);
        await().atMost(Duration.ofSeconds(10)).until(first::isDone);
        enrich("artists", id).expectStatus().isOk();
    }

    // --- An Artist has a short bio -------------------------------------------------------------------------------------

    @Test
    void the_extract_is_the_bio_with_its_article_and_source() {
        var id = artist("Altan");
        STUB.artist = new ArtistFinding(ArtistKind.BAND, List.of(), null, null, List.of(), null, null, Map.of(), "Altan (band)");
        STUB2.bio = WIKIPEDIA;

        var result = enriched(id);

        var stored = getArtist(id);
        assertThat(stored.bio()).isEqualTo(WIKIPEDIA.text());
        assertThat(stored.bioUrl()).isEqualTo("https://en.wikipedia.org/wiki/Altan_(band)");
        assertThat(stored.detailSources()).containsEntry("bio", "stub2");
        assertThat(result.path("filled")).extracting(JsonNode::asText).contains("bio");
        // The article the first source linked is the one asked for
        assertThat(STUB2.calls).contains("bio Altan/Altan (band)");
    }

    @Test
    void a_declared_bio_is_kept_whatever_is_found() {
        var id = artist("Altan");
        put("/api/artists/{id}/profile", Map.of("bio", "Written by alice"), id);
        STUB.bio = WIKIPEDIA;

        enriched(id);

        assertThat(getArtist(id).bio()).isEqualTo("Written by alice");
        assertThat(getArtist(id).bioUrl()).isNull();
        assertThat(getArtist(id).detailSources()).containsEntry("bio", "declared");
    }

    // --- A bio is generated when none is found ---------------------------------------------------------------------------

    @Test
    void a_bio_is_generated_from_the_details() {
        var id = artist("Michael McGoldrick");
        put("/api/artists/{id}", Map.of("kind", "musician"), id);
        put("/api/artists/{id}/profile", Map.of("instruments", List.of("flute", "uilleann pipes"), "origin", "Manchester, England", "activeSince", 1990), id);

        var result = enriched(id);

        var stored = getArtist(id);
        assertThat(stored.bio()).isEqualTo("Michael McGoldrick is a flute and uilleann pipes player from Manchester, England, active since 1990.");
        assertThat(stored.detailSources()).containsEntry("bio", "generated");
        assertThat(stored.bioUrl()).isNull();
        assertThat(result.path("filled")).extracting(JsonNode::asText).contains("bio");
    }

    @Test
    void an_extract_replaces_a_generated_bio() {
        var id = artist("Altan");
        STUB.artist = altan();
        enriched(id);
        assertThat(getArtist(id).detailSources()).containsEntry("bio", "generated");
        STUB.bio = WIKIPEDIA;

        enriched(id);

        assertThat(getArtist(id).bio()).isEqualTo(WIKIPEDIA.text());
        assertThat(getArtist(id).detailSources()).containsEntry("bio", "stub1");
    }

    @Test
    void nothing_known_gives_no_bio() {
        var id = artist("Nobody");

        enriched(id);

        assertThat(getArtist(id).bio()).isNull();
        assertThat(getArtist(id).detailSources()).doesNotContainKey("bio");
    }

    @Test
    void a_generated_bio_follows_the_details_it_states() {
        var id = artist("Altan");
        put("/api/artists/{id}/profile", Map.of("origin", "Donegal"), id);
        enriched(id);
        assertThat(getArtist(id).bio()).contains("Donegal");

        put("/api/artists/{id}/profile", Map.of("origin", "Sligo"), id);
        enriched(id);

        assertThat(getArtist(id).bio()).contains("Sligo").doesNotContain("Donegal");
        assertThat(getArtist(id).detailSources()).containsEntry("bio", "generated");
    }
}
