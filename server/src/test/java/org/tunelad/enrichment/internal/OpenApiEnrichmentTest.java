package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** The OpenAPI description lists the four endpoints that enrich on request, and the credit of a bio. */
class OpenApiEnrichmentTest extends AbstractApiTest {

    @Test
    void the_description_lists_the_enrich_endpoints_with_their_answers() throws Exception {
        var body = client.get().uri("/v3/api-docs").exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        var docs = JsonMapper.builder().build().readTree(body);
        var paths = docs.get("paths");

        for (var kind : new String[]{"albums", "artists", "tunes"}) {
            var post = paths.get("/api/" + kind + "/{id}/enrich").get("post");
            assertThat(post.get("responses").propertyNames()).contains("200", "401", "404", "409");
            assertThat(post.get("security")).isNotNull();
        }
        assertThat(paths.get("/api/tracks/{id}/enrich").get("post").get("responses").propertyNames()).contains("202", "401", "404");
        assertThat(docs.get("components").get("schemas").get("ArtistDTO").get("properties").propertyNames()).contains("bioUrl");
    }
}
