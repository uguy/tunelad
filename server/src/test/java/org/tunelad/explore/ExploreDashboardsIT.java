package org.tunelad.explore;

import org.junit.jupiter.api.Test;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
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

	/** The rows of the table that shows the figures of the Dashboard, as the cells of each. */
	private static List<JsonNode> rows(JsonNode dashboard) {
		return StreamSupport.stream(dashboard.get("layout").get("children").spliterator(), false)
				.filter(node -> "DataTable".equals(node.get("type").asString()))
				.flatMap(node -> StreamSupport.stream(node.get("props").get("data").get("rows").spliterator(), false))
				.toList();
	}

	private static List<String> cells(JsonNode row) {
		var cells = new ArrayList<String>();
		row.get("cells").forEach(cell -> cells.add(cell.asString()));
		return cells;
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
	void dance_type_distribution() {
		createTune("The Kesh", "jig");
		createTune("Morrison's", "jig");
		createTune("Tobin's", "jig");
		createTune("Cooley's", "reel");

		var counts = rows(dashboard("dance-types")).stream().map(ExploreDashboardsIT::cells).toList();

		assertThat(counts).containsExactly(List.of("jig", "3"), List.of("reel", "1"));
	}

	@Test
	void tunes_most_often_played_together() {
		var a = createTune("Cooley's", "reel");
		var b = createTune("The Kesh", "jig");
		var c = createTune("The Banshee", "reel");
		createSet(a, b);
		createSet(a, b, c);
		createSet(a, c);

		var rows = rows(dashboard("tune-pairs"));

		assertThat(rows.stream().map(ExploreDashboardsIT::cells).toList()).contains(
				List.of("Cooley's", "The Kesh", "2"), List.of("Cooley's", "The Banshee", "1"));
		assertThat(rows.get(0).get("href").asString()).isEqualTo("/tunes/" + a);
	}

	@Test
	void a_ranking_never_exceeds_fifty_rows_and_a_tune_row_links_to_the_tune() {
		var ids = IntStream.range(0, 51).mapToObj(i -> createTune("Tune " + i, "reel")).toList();
		ids.forEach(id -> createSet(id));

		var rows = rows(dashboard("top-tunes"));

		assertThat(rows).hasSize(50);
		assertThat(rows).allSatisfy(row -> assertThat(row.get("href").asString()).startsWith("/tunes/"));
	}

	@Test
	void an_artist_row_links_to_the_artist() {
		upload(Map.of("title", "Reels", "description", "A reel", "artist", "Dervish"), KNEES_UP_MP3).expectStatus().isCreated();

		var rows = rows(dashboard("top-artists"));

		assertThat(cells(rows.get(0))).containsExactly("Dervish", "1");
		assertThat(rows.get(0).get("href").asString()).startsWith("/artists/");
	}

	@Test
	void no_ref_reaches_the_browser() {
		createTune("Cooley's", "reel");

		assertThat(dashboard("dance-types").toString()).doesNotContain("\"ref\"");
	}

	@Test
	void an_unknown_dashboard_is_not_found() {
		client.get().uri("/api/explore/dashboards/nope").headers(h -> h.setBearerAuth(BOB_TOKEN)).exchange()
				.expectStatus().isNotFound();
	}

	@Test
	void another_accounts_favourites_and_playlists_are_not_revealed() {
		var track = uploadOk("Secret reels", "A reel", KNEES_UP_MP3);
		client.put().uri("/api/tracks/{id}/favourite", track.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
				.exchange().expectStatus().is2xxSuccessful();
		client.post().uri("/api/playlists").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).bodyValue(Map.of("name", "Private mix"))
				.exchange().expectStatus().is2xxSuccessful();

		var everything = new StringBuilder(get("/api/explore/dashboards", BOB_TOKEN).toString());
		for (var id : List.of("dance-types", "top-tunes", "tune-pairs", "top-artists", "tracks-over-time", "keys")) {
			everything.append(dashboard(id));
		}

		assertThat(everything.toString().toLowerCase()).doesNotContain("favourite", "playlist", "private mix", "secret reels");
	}
}
