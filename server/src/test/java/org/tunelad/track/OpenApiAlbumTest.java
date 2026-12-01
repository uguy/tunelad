package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** The OpenAPI description lists the Album editing, arranging and cover operations and the counts of the cover grid. */
class OpenApiAlbumTest extends AbstractApiTest {

    @Test
    void the_description_lists_the_album_operations() throws Exception {
        var body = client.get().uri("/v3/api-docs").exchange().expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();
        var docs = JsonMapper.builder().build().readTree(body);
        var paths = docs.get("paths");
        var schemas = docs.get("components").get("schemas");

        assertThat(paths.get("/api/albums/{id}").propertyNames()).containsExactlyInAnyOrder("get", "put", "delete");
        assertThat(paths.get("/api/albums/{id}").get("put").get("responses").propertyNames()).contains("200", "400", "401", "404", "409");
        assertThat(paths.get("/api/albums/{id}").get("delete").get("responses").propertyNames()).contains("204", "401", "404");
        assertThat(paths.get("/api/albums/{id}/tracks").propertyNames()).containsExactlyInAnyOrder("post", "put");
        assertThat(paths.get("/api/albums/{id}/tracks").get("post").get("responses").propertyNames()).contains("204", "400", "401", "403", "404");
        assertThat(paths.get("/api/albums/{id}/tracks").get("put").get("responses").propertyNames()).contains("204", "400", "401", "403", "404");
        assertThat(paths.get("/api/albums/{id}/cover").propertyNames()).containsExactlyInAnyOrder("get", "put", "delete");
        assertThat(paths.get("/api/albums/{id}/cover").get("put").get("responses").propertyNames()).contains("204", "400", "401", "404", "413");
        assertThat(paths.get("/api/tracks").propertyNames()).contains("get", "post", "patch");
        assertThat(paths.get("/api/tracks").get("patch").get("responses").propertyNames()).contains("204", "400", "401", "403", "404");

        var album = StreamSupport.stream(schemas.get("AlbumDTO").get("properties").propertyNames().spliterator(), false).toList();
        assertThat(album).contains("trackCount", "playableTrackCount", "description", "detailSources", "durationSeconds");
        var track = StreamSupport.stream(schemas.get("TrackDTO").get("properties").propertyNames().spliterator(), false).toList();
        assertThat(track).contains("createdAt", "durationSeconds");
        assertThat(schemas.propertyNames()).contains("AlbumUpdate", "TrackIds", "TracksArtistEdit");

        var refs = new ArrayList<String>();
        collectRefs(docs, refs);
        for (var ref : refs) {
            assertThat(schemas.has(ref.substring(ref.lastIndexOf('/') + 1))).as(ref).isTrue();
        }
    }

    private static void collectRefs(JsonNode node, List<String> refs) {
        if (node.has("$ref")) {
            refs.add(node.get("$ref").asString());
        }
        node.forEach(child -> collectRefs(child, refs));
    }
}
