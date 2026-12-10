package org.tunelad.tune;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TuneStatisticsIT extends AbstractApiTest {

	@Autowired
	TuneStatistics statistics;

	private void tune(String name, String danceType, String key, List<String> aliases) {
		var body = new java.util.HashMap<String, Object>(Map.of("name", name, "danceType", danceType, "aliases", aliases));
		if (key != null) {
			body.put("key", key);
		}
		client.post().uri("/api/tunes").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
				.contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange().expectStatus().isCreated();
	}

	@Test
	void counts_the_tunes_by_dance_type_biggest_first() {
		tune("Cooley's", "reel", null, List.of());
		tune("The Kesh", "jig", null, List.of());
		tune("The Banshee", "reel", null, List.of());

		assertThat(statistics.countByDanceType().collectList().block())
				.containsExactly(new DanceTypeCount(DanceType.REEL, 2), new DanceTypeCount(DanceType.JIG, 1));
	}

	@Test
	void counts_the_usual_keys_leaving_out_tunes_without_one() {
		tune("Cooley's", "reel", "Edorian", List.of());
		tune("The Banshee", "reel", "Edorian", List.of());
		tune("The Kesh", "jig", "Gmajor", List.of());
		tune("The Silver Spear", "reel", null, List.of());

		assertThat(statistics.keysDistribution().collectList().block())
				.containsExactly(new KeyCount("Edorian", 2), new KeyCount("Gmajor", 1));
		assertThat(statistics.keysDistribution(DanceType.JIG).collectList().block())
				.containsExactly(new KeyCount("Gmajor", 1));
	}

	@Test
	void finds_tunes_by_name_or_alias_ignoring_case() {
		tune("Cooley's", "reel", null, List.of("Coleys"));
		tune("The Kesh", "jig", null, List.of("Kesh Jig"));
		tune("The Banshee", "reel", null, List.of());

		assertThat(statistics.findByName("COOL", 10).map(TuneDTO::name).collectList().block()).containsExactly("Cooley's");
		assertThat(statistics.findByName("kesh jig", 10).map(TuneDTO::name).collectList().block()).containsExactly("The Kesh");
		assertThat(statistics.findByName("the", 1).map(TuneDTO::name).collectList().block()).containsExactly("The Banshee");
		assertThat(statistics.findByName("  ", 10).collectList().block()).isEmpty();
	}
}
