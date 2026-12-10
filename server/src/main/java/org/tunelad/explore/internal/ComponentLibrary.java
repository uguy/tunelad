package org.tunelad.explore.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The fixed set of components a layout may use and the properties each one accepts: nothing else is ever rendered. */
public final class ComponentLibrary {

	/** What a property holds. A {@code REF} names a query result; {@code COLUMN} and {@code COLUMNS} name its columns. */
	public enum Kind { TEXT, INT, REF, VALUE_REF, COLUMN, COLUMNS, OPTIONS }

	/**
	 * @param min      for an {@code INT}, the smallest value
	 * @param max      for a {@code TEXT}, the most characters; for an {@code INT}, the largest value
	 * @param dataProp for a {@code COLUMN} or {@code COLUMNS}, the {@code REF} property whose result owns the columns
	 */
	public record Prop(Kind kind, int min, int max, boolean required, String dataProp) {}

	public record Component(String type, boolean container, Map<String, Prop> props) {}

	public static final int MAX_DEPTH = 6;
	public static final int MAX_NODES = 100;
	public static final int MAX_OPTIONS = 12;

	private static final Map<String, Component> COMPONENTS = Map.ofEntries(
			entry("Stack", true, Map.of()),
			entry("Grid", true, Map.of("columns", integer(1, 4, true))),
			entry("Heading", false, Map.of("text", text(120, true), "level", integer(1, 3, false))),
			entry("Text", false, Map.of("text", text(500, true))),
			entry("StatTile", false, Map.of("label", text(60, true), "value", new Prop(Kind.VALUE_REF, 0, 0, true, null),
					"hint", text(120, false))),
			entry("BarChart", false, Map.of("title", text(120, true), "data", ref(), "labelColumn", column("data"),
					"valueColumn", column("data"))),
			entry("TimeChart", false, Map.of("title", text(120, true), "data", ref(), "xColumn", column("data"),
					"yColumn", column("data"))),
			entry("DataTable", false, Map.of("title", text(120, false), "data", ref(),
					"columns", new Prop(Kind.COLUMNS, 0, 0, true, "data"))),
			entry("TuneList", false, Map.of("data", ref())),
			entry("SetCard", false, Map.of("data", ref())),
			entry("FilterChips", false, Map.of("options", new Prop(Kind.OPTIONS, 0, 0, true, null))));

	private ComponentLibrary() {
	}

	/** The component of this type, empty when the library has none. */
	public static Optional<Component> find(String type) {
		return Optional.ofNullable(COMPONENTS.get(type));
	}

	public static List<String> types() {
		return COMPONENTS.keySet().stream().sorted().toList();
	}

	private static Map.Entry<String, Component> entry(String type, boolean container, Map<String, Prop> props) {
		return Map.entry(type, new Component(type, container, props));
	}

	private static Prop text(int max, boolean required) {
		return new Prop(Kind.TEXT, 0, max, required, null);
	}

	private static Prop integer(int min, int max, boolean required) {
		return new Prop(Kind.INT, min, max, required, null);
	}

	private static Prop ref() {
		return new Prop(Kind.REF, 0, 0, true, null);
	}

	private static Prop column(String dataProp) {
		return new Prop(Kind.COLUMN, 0, 0, true, dataProp);
	}
}
