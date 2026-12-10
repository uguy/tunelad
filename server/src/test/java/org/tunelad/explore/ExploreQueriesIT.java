package org.tunelad.explore;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for openspec/changes/add-explore-generative-ui/specs/explore/dashboards, the queries. */
class ExploreQueriesIT extends AbstractApiTest {

	private static final String BOB_TOKEN = TestTokens.bearer("bob", "Bob Smith");

	private JsonNode query(String uri) {
		return client.get().uri("/api/explore/queries/" + uri).headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isOk().expectBody(JsonNode.class).returnResult().getResponseBody();
	}

	private static List<JsonNode> rows(JsonNode answer) {
		return StreamSupport.stream(answer.spliterator(), false).toList();
	}

	private static List<String> keys(JsonNode row) {
		var names = new ArrayList<String>();
		row.propertyNames().forEach(names::add);
		return names;
	}

	@Test
	void dance_types_count_the_tunes_of_each() {
		createTune("The Kesh", "jig");
		createTune("Morrison's", "jig");
		createTune("Tobin's", "jig");
		createTune("Cooley's", "reel");

		var rows = rows(query("dance_types"));

		assertThat(rows).extracting(r -> r.get("Dance type").asString()).containsExactly("jig", "reel");
		assertThat(rows).extracting(r -> r.get("Tunes").asInt()).containsExactly(3, 1);
		assertThat(rows.get(0).get("Tunes").isNumber()).isTrue();
		assertThat(keys(rows.get(0))).containsExactly("Dance type", "Tunes");
	}

	@Test
	void pairs_are_counted_by_sets_with_names_and_a_link_to_the_first_tune() {
		var a = createTune("Cooley's", "reel");
		var b = createTune("The Kesh", "jig");
		var c = createTune("The Banshee", "reel");
		createSet(a, b);
		createSet(a, b, c);
		createSet(a, c);

		var rows = rows(query("tune_pairs"));

		assertThat(keys(rows.get(0))).containsExactly("First tune", "Second tune", "Sets", "href");
		assertThat(rows.get(0).get("First tune").asString()).isEqualTo("Cooley's");
		assertThat(rows.get(0).get("Second tune").asString()).isEqualTo("The Kesh");
		assertThat(rows.get(0).get("Sets").asInt()).isEqualTo(2);
		assertThat(rows.get(0).get("href").asString()).isEqualTo("/tunes/" + a);
		var withBanshee = rows.stream().filter(r -> r.get("First tune").asString().equals("Cooley's")
				&& r.get("Second tune").asString().equals("The Banshee")).findFirst().orElseThrow();
		assertThat(withBanshee.get("Sets").asInt()).isEqualTo(1);
	}

	@Test
	void a_ranking_stops_at_fifty_rows_and_each_row_links_to_its_tune() {
		IntStream.range(0, 51).mapToObj(i -> createTune("Tune " + i, "reel")).forEach(id -> createSet(id));

		var rows = rows(query("top_tunes?limit=50"));

		assertThat(rows).hasSize(50);
		assertThat(rows).allSatisfy(row -> assertThat(row.get("href").asString()).startsWith("/tunes/"));
		assertThat(rows(query("top_tunes?limit=1"))).hasSize(1);
	}

	@Test
	void a_row_without_a_page_has_no_href_key() {
		createTune("Cooley's", "reel");

		assertThat(keys(rows(query("dance_types")).get(0))).doesNotContain("href");
	}

	@Test
	void keys_accept_a_dance_type_choice() {
		query("keys?danceType=jig");
	}

	@Test
	void an_invalid_argument_is_refused() {
		for (var uri : List.of("top_tunes?limit=1000", "top_tunes?limit=0", "top_tunes?limit=ten", "top_tunes?colour=red",
				"keys?danceType=foxtrot")) {
			client.get().uri("/api/explore/queries/" + uri).headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
					.expectStatus().isBadRequest();
		}
	}

	@Test
	void an_unknown_query_is_not_found() {
		client.get().uri("/api/explore/queries/nope").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isNotFound();
	}

	@Test
	void anonymous_request_is_refused() {
		client.get().uri("/api/explore/queries/dance_types").exchange().expectStatus().isUnauthorized();
	}

	@Test
	void a_query_within_the_limit_answers_without_retry_after() {
		client.get().uri("/api/explore/queries/dance_types").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isOk().expectHeader().doesNotExist("Retry-After");
	}

	@Test
	void no_answer_reveals_favourites_or_playlists() {
		var track = uploadOk("Secret reels", "A reel", KNEES_UP_MP3);
		client.put().uri("/api/tracks/{id}/favourite", track.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
				.exchange().expectStatus().is2xxSuccessful();
		client.post().uri("/api/playlists").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue(java.util.Map.of("name", "Private mix"))
				.exchange().expectStatus().is2xxSuccessful();

		var everything = new StringBuilder();
		for (var name : List.of("dance_types", "top_tunes", "tune_pairs", "top_artists", "tracks_over_time", "keys")) {
			everything.append(query(name));
		}

		assertThat(everything.toString().toLowerCase()).doesNotContain("favourite", "playlist", "private mix", "secret reels");
	}
}
