package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.explore.LayoutNode;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class LayoutValidatorTest {

	private static final Map<String, List<String>> RESULTS = Map.of("data", List.of("Tune", "Sets"));

	private static Map<String, Object> ref() {
		return Map.of("ref", "data");
	}

	private static List<String> errors(LayoutNode node) {
		return LayoutValidator.validate(node, RESULTS);
	}

	private static LayoutNode node(String type, Map<String, Object> props) {
		return LayoutNode.of(type, props);
	}

	@Test
	void lists_the_eleven_components() {
		assertThat(ComponentLibrary.types()).containsExactly("BarChart", "DataTable", "FilterChips", "Grid", "Heading",
				"SetCard", "Stack", "StatTile", "Text", "TimeChart", "TuneList");
	}

	@Test
	void a_valid_tree_passes() {
		var tree = LayoutNode.of("Stack", Map.of(),
				node("Heading", Map.of("text", "Hi", "level", 2)),
				LayoutNode.of("Grid", Map.of("columns", 2),
						node("StatTile", Map.of("label", "Top", "value", Map.of("ref", "data", "column", "Tune"), "hint", "h")),
						node("BarChart", Map.of("title", "t", "data", ref(), "labelColumn", "Tune", "valueColumn", "Sets"))),
				node("DataTable", Map.of("data", ref(), "columns", List.of("Tune", "Sets"))),
				node("TuneList", Map.of("data", ref())),
				node("FilterChips", Map.of("options", List.of(Map.of("label", "l", "text", "t")))));

		assertThat(errors(tree)).isEmpty();
	}

	@Test
	void rejects_an_unknown_component() {
		assertThat(errors(node("Script", Map.of()))).singleElement().asString().contains("unknown component Script");
	}

	@Test
	void rejects_an_unknown_prop() {
		assertThat(errors(node("Text", Map.of("text", "x", "onclick", "evil()")))).singleElement().asString().contains("unknown prop onclick");
	}

	@Test
	void rejects_a_wrong_type_or_length_or_range() {
		assertThat(errors(node("Text", Map.of("text", 3)))).singleElement().asString().contains("must be text");
		assertThat(errors(node("Text", Map.of("text", "x".repeat(501))))).singleElement().asString().contains("longer than 500");
		assertThat(errors(node("Heading", Map.of("text", "x".repeat(121))))).hasSize(1);
		assertThat(errors(node("Heading", Map.of("text", "x", "level", 4)))).singleElement().asString().contains("from 1 to 3");
		assertThat(errors(LayoutNode.of("Grid", Map.of("columns", "2")))).singleElement().asString().contains("integer");
		assertThat(errors(LayoutNode.of("Grid", Map.of("columns", 5)))).hasSize(1);
		assertThat(errors(node("StatTile", Map.of("label", "x".repeat(61), "value", Map.of("ref", "data", "column", "Tune"))))).hasSize(1);
		assertThat(errors(node("FilterChips", Map.of("options", List.of(Map.of("label", "l", "text", "x".repeat(201))))))).hasSize(1);
	}

	@Test
	void rejects_a_missing_required_prop() {
		assertThat(errors(node("Text", Map.of()))).singleElement().asString().contains("missing prop text");
	}

	@Test
	void rejects_a_ref_to_a_result_that_does_not_exist() {
		assertThat(errors(node("TuneList", Map.of("data", Map.of("ref", "nope"))))).singleElement().asString().contains("no result named nope");
		assertThat(errors(node("TuneList", Map.of("data", "data")))).hasSize(1);
		assertThat(errors(node("StatTile", Map.of("label", "l", "value", Map.of("ref", "nope", "column", "Tune"))))).hasSize(1);
	}

	@Test
	void rejects_a_column_that_does_not_exist() {
		assertThat(errors(node("BarChart", Map.of("title", "t", "data", ref(), "labelColumn", "Nope", "valueColumn", "Sets"))))
				.singleElement().asString().contains("no column Nope");
		assertThat(errors(node("DataTable", Map.of("data", ref(), "columns", List.of("Tune", "Nope"))))).hasSize(1);
		assertThat(errors(node("StatTile", Map.of("label", "l", "value", Map.of("ref", "data", "column", "Nope"))))).hasSize(1);
	}

	@Test
	void rejects_children_on_a_leaf_component() {
		var leaf = LayoutNode.of("Text", Map.of("text", "x"), node("Text", Map.of("text", "y")));

		assertThat(errors(leaf)).singleElement().asString().contains("takes no children");
	}

	@Test
	void rejects_a_tree_deeper_than_six_levels() {
		var tree = node("Text", Map.of("text", "x"));
		for (int i = 0; i < 6; i++) tree = LayoutNode.of("Stack", Map.of(), tree);

		assertThat(errors(tree)).anyMatch(e -> e.contains("deeper than 6"));
		assertThat(errors(LayoutNode.of("Stack", Map.of(), LayoutNode.of("Stack", Map.of(), LayoutNode.of("Stack", Map.of(),
				LayoutNode.of("Stack", Map.of(), LayoutNode.of("Stack", Map.of(), node("Text", Map.of("text", "x"))))))))).isEmpty();
	}

	@Test
	void rejects_more_than_a_hundred_nodes() {
		var children = IntStream.range(0, 100).mapToObj(i -> node("Text", Map.of("text", "x"))).toArray(LayoutNode[]::new);

		assertThat(errors(LayoutNode.of("Stack", Map.of(), children))).singleElement().asString().contains("101 nodes");
	}

	@Test
	void reports_every_problem_at_once() {
		var tree = LayoutNode.of("Stack", Map.of(), node("Script", Map.of()), node("Text", Map.of()));

		assertThat(errors(tree)).hasSize(2);
	}
}
