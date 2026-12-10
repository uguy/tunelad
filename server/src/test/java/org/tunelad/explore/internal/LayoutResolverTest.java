package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.explore.LayoutNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LayoutResolverTest {

	private static final QueryResult RESULT = new QueryResult(List.of("Tune", "Sets"), List.of(
			QueryResult.Row.linked("/tunes/t1", "Cooley's", 5L), QueryResult.Row.of("Kesh", 3L)));

	@Test
	void replaces_data_refs_by_columns_and_rows_with_hrefs() {
		var layout = LayoutNode.of("Stack", Map.of(), LayoutNode.of("TuneList", Map.of("data", Map.of("ref", "data"))));

		var resolved = LayoutResolver.resolve(layout, Map.of("data", RESULT));

		var data = (Map<?, ?>) resolved.children().get(0).props().get("data");
		assertThat(data.get("columns")).isEqualTo(List.of("Tune", "Sets"));
		var rows = (List<?>) data.get("rows");
		assertThat(rows.get(0)).isEqualTo(Map.of("cells", List.of("Cooley's", 5L), "href", "/tunes/t1"));
		assertThat(rows.get(1)).isEqualTo(Map.of("cells", List.of("Kesh", 3L)));
	}

	@Test
	void replaces_a_stat_tile_value_by_the_literal_cell() {
		var tile = LayoutNode.of("StatTile", Map.of("label", "l", "value", Map.of("ref", "data", "column", "Sets", "row", 1)));

		var resolved = LayoutResolver.resolve(tile, Map.of("data", RESULT));

		assertThat(resolved.props()).containsEntry("value", 3L).containsEntry("label", "l");
	}

	@Test
	void the_row_defaults_to_the_first_and_a_missing_row_shows_a_dash() {
		var first = LayoutNode.of("StatTile", Map.of("label", "l", "value", Map.of("ref", "data", "column", "Tune")));
		var missing = LayoutNode.of("StatTile", Map.of("label", "l", "value", Map.of("ref", "data", "column", "Tune", "row", 9)));

		assertThat(LayoutResolver.resolve(first, Map.of("data", RESULT)).props()).containsEntry("value", "Cooley's");
		assertThat(LayoutResolver.resolve(missing, Map.of("data", RESULT)).props()).containsEntry("value", "–");
	}
}
