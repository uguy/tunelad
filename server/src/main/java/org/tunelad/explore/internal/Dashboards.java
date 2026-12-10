package org.tunelad.explore.internal;

import org.tunelad.explore.LayoutNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The fixed Dashboards: each runs named queries and lays their results out with components, by ref. */
public final class Dashboards {

	/** A query to run for a Dashboard, whose result the layout refers to by the name it is stored under. */
	public record Call(String query, Map<String, Object> args) {}

	/** @param queries the calls by result name, so that the layout can refer to each result */
	public record Definition(String id, String title, String description, Map<String, Call> queries, LayoutNode layout) {}

	private static final List<Definition> ALL = List.of(
			definition("dance-types", "Dance types",
					"How many Tunes there are of each Dance type.",
					"dance_types", "Dance type", "Tunes", "Tunes per Dance type", "Most common Dance type"),
			definition("top-tunes", "Most played Tunes",
					"The Tunes that appear in the most Sets.",
					"top_tunes", "Tune", "Sets", "Sets per Tune", "Most played Tune"),
			tunePairs(),
			definition("top-artists", "Artists by Tracks",
					"The Artists with the most Tracks.",
					"top_artists", "Artist", "Tracks", "Tracks per Artist", "Artist with most Tracks"),
			tracksOverTime(),
			definition("keys", "Keys",
					"The usual keys of the Tunes.",
					"keys", "Key", "Tunes", "Tunes per key", "Most common key"));

	private Dashboards() {
	}

	public static List<Definition> all() {
		return ALL;
	}

	public static Optional<Definition> find(String id) {
		return ALL.stream().filter(dashboard -> dashboard.id().equals(id)).findFirst();
	}

	private static Map<String, Object> ref(String name) {
		return Map.of("ref", name);
	}

	private static LayoutNode heading(String text) {
		return LayoutNode.of("Heading", Map.of("text", text, "level", 1));
	}

	private static Map<String, Call> single(String query) {
		var queries = new LinkedHashMap<String, Call>();
		queries.put("data", new Call(query, Map.of()));
		return queries;
	}

	/** A Dashboard of one ranking: its leading figure, a bar chart and the same figures as a table. */
	private static Definition definition(String id, String title, String description, String query, String label,
	                                     String value, String chartTitle, String tileLabel) {
		var layout = LayoutNode.of("Stack", Map.of(),
				heading(title),
				LayoutNode.of("StatTile", Map.of("label", tileLabel, "value", Map.of("ref", "data", "column", label, "row", 0))),
				LayoutNode.of("BarChart", Map.of("title", chartTitle, "data", ref("data"), "labelColumn", label, "valueColumn", value)),
				LayoutNode.of("DataTable", Map.of("data", ref("data"), "columns", List.of(label, value))));
		return new Definition(id, title, description, single(query), layout);
	}

	private static Definition tunePairs() {
		var layout = LayoutNode.of("Stack", Map.of(),
				heading("Tunes played together"),
				LayoutNode.of("Text", Map.of("text", "Pairs of Tunes played one right after the other, counted once per Set.")),
				LayoutNode.of("DataTable", Map.of("data", ref("data"), "columns", List.of("First tune", "Second tune", "Sets"))));
		return new Definition("tune-pairs", "Tunes played together",
				"The pairs of Tunes most often played one right after the other in a Set.", single("tune_pairs"), layout);
	}

	private static Definition tracksOverTime() {
		var layout = LayoutNode.of("Stack", Map.of(),
				heading("Tracks added over time"),
				LayoutNode.of("TimeChart", Map.of("title", "Tracks added per month", "data", ref("data"), "xColumn", "Month", "yColumn", "Tracks")),
				LayoutNode.of("DataTable", Map.of("data", ref("data"), "columns", List.of("Month", "Tracks"))));
		return new Definition("tracks-over-time", "Tracks added over time",
				"How many Tracks were added each month.", single("tracks_over_time"), layout);
	}
}
