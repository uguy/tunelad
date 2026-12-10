package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.set.SetStatistics;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneStatistics;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** tools.json is the one description of the queries for models; it must not drift from the registry. */
class ExploreToolsTest {

	private static JsonNode tools() throws IOException {
		try (var in = ExploreToolsTest.class.getResourceAsStream("/explore/tools.json")) {
			assertThat(in).as("explore/tools.json on the classpath").isNotNull();
			return JsonMapper.builder().build().readTree(in);
		}
	}

	private static List<String> texts(JsonNode array) {
		return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asString).toList();
	}

	@Test
	void describes_exactly_the_queries_of_the_registry() throws IOException {
		var queries = Queries.all(mock(TuneStatistics.class), mock(SetStatistics.class), mock(TrackStatistics.class),
				mock(TuneCatalog.class));
		var tools = tools();

		assertThat(tools.size()).isEqualTo(queries.size());
		for (var i = 0; i < queries.size(); i++) {
			var query = queries.get(i);
			var tool = tools.get(i);
			assertThat(tool.get("name").asString()).isEqualTo(query.name());
			assertThat(tool.get("description").asString()).isNotBlank();
			assertThat(StreamSupport.stream(tool.get("columns").spliterator(), false).map(c -> c.get("name").asString()).toList())
					.as("columns of %s", query.name()).isEqualTo(query.columns());
			assertThat(tool.get("columns")).allSatisfy(c -> assertThat(c.get("type").asString()).isIn("string", "number"));
			assertThat(tool.get("arguments").size()).as("arguments of %s", query.name()).isEqualTo(query.arguments().size());
			for (var j = 0; j < query.arguments().size(); j++) {
				var arg = query.arguments().get(j);
				var declared = tool.get("arguments").get(j);
				assertThat(declared.get("name").asString()).isEqualTo(arg.name());
				assertThat(declared.get("type").asString()).isEqualTo(arg.type());
				if (arg.type().equals("int")) {
					assertThat(declared.get("min").asInt()).isEqualTo(arg.min());
					assertThat(declared.get("max").asInt()).isEqualTo(arg.max());
					// An omitted integer means the most rows
					assertThat(declared.get("default").asInt()).isEqualTo(arg.max());
				} else {
					assertThat(texts(declared.get("choices"))).isEqualTo(new ArrayList<>(arg.choices()));
				}
			}
		}
	}
}
