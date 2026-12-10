package org.tunelad.explore;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for openspec/changes/add-explore-generative-ui/specs/explore/dashboards. */
class ExploreDashboardsIT extends AbstractApiTest {

	private static final String BOB_TOKEN = TestTokens.bearer("bob", "Bob Smith");

	private JsonNode get(String uri, String token) {
		return client.get().uri(uri).headers(h -> h.setBearerAuth(token)).exchange()
				.expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
	}

	private JsonNode dashboard(String id) {
		return get("/api/explore/dashboards/" + id, BOB_TOKEN);
	}

	@Test
	void questions_do_not_exist_while_the_assistant_is_off() {
		client.post().uri("/api/explore/questions").headers(h -> h.setBearerAuth(BOB_TOKEN))
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue(Map.of("text", "Top tunes?"))
				.exchange().expectStatus().isNotFound();
		client.get().uri("/api/explore/questions/nope").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isNotFound();
	}

	@Test
	void anonymous_request_is_refused() {
		client.get().uri("/api/explore/dashboards").exchange().expectStatus().isUnauthorized();
		client.get().uri("/api/explore/dashboards/keys").exchange().expectStatus().isUnauthorized();
	}

	@Test
	void lists_the_six_dashboards_in_order() {
		var list = get("/api/explore/dashboards", BOB_TOKEN);

		assertThat(StreamSupport.stream(list.spliterator(), false).map(d -> d.get("id").asString()).toList())
				.containsExactly("dance-types", "top-tunes", "tune-pairs", "top-artists", "tracks-over-time", "keys");
		assertThat(list.get(0).get("title").asString()).isNotBlank();
		assertThat(list.get(0).get("description").asString()).isNotBlank();
	}

	@Test
	void each_dashboard_answers_its_program_naming_its_query() {
		var queries = Map.of("dance-types", "dance_types", "top-tunes", "top_tunes", "tune-pairs", "tune_pairs",
				"top-artists", "top_artists", "tracks-over-time", "tracks_over_time", "keys", "keys");

		queries.forEach((id, query) -> {
			var dashboard = dashboard(id);

			assertThat(dashboard.get("id").asString()).isEqualTo(id);
			assertThat(dashboard.get("title").asString()).isNotBlank();
			assertThat(dashboard.get("description").asString()).isNotBlank();
			assertThat(dashboard.get("program").asString()).as(id).startsWith("root = Stack(")
					.contains("Query(\"" + query + "\"");
			assertThat(dashboard.has("layout")).isFalse();
		});
	}

	@Test
	void an_unknown_dashboard_is_not_found() {
		client.get().uri("/api/explore/dashboards/nope").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isNotFound();
	}
}
