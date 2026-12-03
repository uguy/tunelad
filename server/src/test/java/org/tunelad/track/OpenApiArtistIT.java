package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import tools.jackson.databind.json.JsonMapper;

import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** The OpenAPI description lists the Artist details, counts and photo operations. */
class OpenApiArtistIT extends AbstractApiTest {

    @Test
    void the_description_lists_the_artist_details_and_operations() throws Exception {
        var body = client.get().uri("/v3/api-docs").exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        var docs = JsonMapper.builder().build().readTree(body);
        var paths = docs.get("paths");
        var schemas = docs.get("components").get("schemas");

        assertThat(paths.get("/api/artists/{id}/profile").propertyNames()).containsExactly("put");
        assertThat(paths.get("/api/artists/{id}/photo").propertyNames()).containsExactlyInAnyOrder("get", "put", "delete");
        assertThat(paths.get("/api/artists/{id}/photo").get("get").get("responses").propertyNames()).contains("200", "404");
        assertThat(paths.get("/api/artists/{id}/photo").get("put").get("responses").propertyNames()).contains("204", "400", "401", "404", "413");

        var artist = StreamSupport.stream(schemas.get("ArtistDTO").get("properties").propertyNames().spliterator(), false).toList();
        assertThat(artist).contains("origin", "activeSince", "instruments", "bio", "website", "photoUrl", "detailSources",
                "trackCount", "albumCount", "tuneCount");
        var ref = schemas.get("ArtistDTO").get("properties").get("members").get("items").get("$ref").asString();
        assertThat(schemas.get(ref.substring(ref.lastIndexOf('/') + 1)).get("properties").propertyNames()).contains("from", "until");
        assertThat(schemas.get("AlbumDTO").get("properties").propertyNames()).contains("description", "detailSources");
        assertThat(schemas.propertyNames()).contains("ProfileEdit", "MemberEdit", "NameEdit", "BandsEdit", "BandEdit");
        assertThat(paths.get("/api/artists/{id}/bands").get("put").get("responses").propertyNames()).contains("200", "400", "401", "403", "404", "409");
        assertThat(paths.get("/api/artists/{id}/name").get("put").get("responses").propertyNames()).contains("200", "400", "401", "403", "404", "409");
    }

    @Test
    void the_description_lists_the_artist_browsing_endpoints_and_resolves_every_reference() throws Exception {
        var body = client.get().uri("/v3/api-docs").exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        var docs = JsonMapper.builder().build().readTree(body);
        var paths = docs.get("paths");
        var schemas = docs.get("components").get("schemas");

        var list = paths.get("/api/artists").get("get");
        var parameters = StreamSupport.stream(list.get("parameters").spliterator(), false).map(p -> p.get("name").asString()).toList();
        assertThat(parameters).contains("q", "kind", "instrument", "needsInfo", "sort", "limit", "after");
        assertThat(list.get("responses").propertyNames()).contains("200", "400");
        assertThat(paths.get("/api/artists/{id}/albums").get("get").get("responses").propertyNames()).contains("200", "404");
        assertThat(paths.get("/api/artists/{id}/tracks").get("get").get("responses").propertyNames()).contains("200", "400", "404");
        assertThat(schemas.propertyNames()).contains("ArtistPage", "TopTune");
        assertThat(schemas.get("ArtistDTO").get("properties").propertyNames()).contains("completeness", "topTunes");

        // Every reference points at a schema that exists
        var refs = new java.util.ArrayList<String>();
        collectRefs(docs, refs);
        assertThat(refs).isNotEmpty();
        for (var ref : refs) {
            assertThat(ref).startsWith("#/components/schemas/");
            assertThat(schemas.has(ref.substring(ref.lastIndexOf('/') + 1))).as(ref).isTrue();
        }
    }

    private static void collectRefs(tools.jackson.databind.JsonNode node, java.util.List<String> refs) {
        if (node.has("$ref")) {
            refs.add(node.get("$ref").asString());
        }
        node.forEach(child -> collectRefs(child, refs));
    }
}
