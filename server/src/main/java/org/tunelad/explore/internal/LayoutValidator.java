package org.tunelad.explore.internal;

import org.tunelad.explore.LayoutNode;
import org.tunelad.explore.internal.ComponentLibrary.Prop;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Checks a whole layout tree against the component library before anything is rendered, whoever composed it. Every
 * rule that fails is listed, with the path of the node, so that a composer can be told what to correct.
 */
public final class LayoutValidator {

	private LayoutValidator() {
	}

	/**
	 * @param resultColumns the columns of each query result the layout may refer to, by result name
	 * @return the errors; empty when the layout is valid
	 */
	public static List<String> validate(LayoutNode root, Map<String, List<String>> resultColumns) {
		var errors = new ArrayList<String>();
		var nodes = new int[1];
		visit(root, "$", 1, resultColumns, errors, nodes);
		if (nodes[0] > ComponentLibrary.MAX_NODES) {
			errors.add("The layout has " + nodes[0] + " nodes, at most " + ComponentLibrary.MAX_NODES + " allowed");
		}
		return errors;
	}

	private static void visit(LayoutNode node, String path, int depth, Map<String, List<String>> results,
	                          List<String> errors, int[] nodes) {
		nodes[0]++;
		if (depth > ComponentLibrary.MAX_DEPTH) {
			errors.add(path + ": deeper than " + ComponentLibrary.MAX_DEPTH + " levels");
			return;
		}
		var component = ComponentLibrary.find(node.type());
		if (component.isEmpty()) {
			errors.add(path + ": unknown component " + node.type());
			return;
		}
		var spec = component.get();
		checkProps(node, path, spec, results, errors);
		if (!spec.container() && !node.children().isEmpty()) {
			errors.add(path + ": " + node.type() + " takes no children");
			return;
		}
		for (int i = 0; i < node.children().size(); i++) {
			visit(node.children().get(i), path + ".children[" + i + "]", depth + 1, results, errors, nodes);
		}
	}

	private static void checkProps(LayoutNode node, String path, ComponentLibrary.Component spec,
	                               Map<String, List<String>> results, List<String> errors) {
		var where = path + " (" + node.type() + ")";
		node.props().forEach((name, value) -> {
			var prop = spec.props().get(name);
			if (prop == null) {
				errors.add(where + ": unknown prop " + name);
			} else {
				checkValue(where + "." + name, prop, value, node.props(), spec, results, errors);
			}
		});
		spec.props().forEach((name, prop) -> {
			if (prop.required() && !node.props().containsKey(name)) errors.add(where + ": missing prop " + name);
		});
	}

	private static void checkValue(String where, Prop prop, Object value, Map<String, Object> props,
	                               ComponentLibrary.Component spec, Map<String, List<String>> results, List<String> errors) {
		switch (prop.kind()) {
			case TEXT -> {
				if (!(value instanceof String text)) errors.add(where + ": must be text");
				else if (text.length() > prop.max()) errors.add(where + ": longer than " + prop.max() + " characters");
			}
			case INT -> {
				if (!isInteger(value)) errors.add(where + ": must be an integer");
				else if (((Number) value).longValue() < prop.min() || ((Number) value).longValue() > prop.max()) {
					errors.add(where + ": must be from " + prop.min() + " to " + prop.max());
				}
			}
			case REF -> resultOf(where, value, results, errors);
			case VALUE_REF -> checkValueRef(where, value, results, errors);
			case COLUMN -> {
				if (!(value instanceof String column)) errors.add(where + ": must be a column name");
				else checkColumns(where, List.of(column), props.get(prop.dataProp()), results, errors);
			}
			case COLUMNS -> {
				if (!(value instanceof List<?> list) || list.stream().anyMatch(c -> !(c instanceof String))) {
					errors.add(where + ": must be a list of column names");
				} else {
					checkColumns(where, list.stream().map(String.class::cast).toList(), props.get(prop.dataProp()), results, errors);
				}
			}
			case OPTIONS -> checkOptions(where, value, errors);
		}
	}

	private static boolean isInteger(Object value) {
		return value instanceof Integer || value instanceof Long || value instanceof Short;
	}

	/** The columns of the result a ref names, empty when the ref is malformed or unknown (which is reported there). */
	private static Optional<List<String>> resultOf(String where, Object ref, Map<String, List<String>> results, List<String> errors) {
		if (!(ref instanceof Map<?, ?> map) || map.size() != 1 || !(map.get("ref") instanceof String name)) {
			errors.add(where + ": must be {\"ref\": \"<result name>\"}");
			return Optional.empty();
		}
		var columns = results.get(name);
		if (columns == null) errors.add(where + ": no result named " + name);
		return Optional.ofNullable(columns);
	}

	private static void checkValueRef(String where, Object value, Map<String, List<String>> results, List<String> errors) {
		if (!(value instanceof Map<?, ?> map) || !map.containsKey("ref") || !map.containsKey("column")
				|| !java.util.Set.of("ref", "column", "row").containsAll(map.keySet())) {
			errors.add(where + ": must be {\"ref\", \"column\", \"row\"}");
			return;
		}
		if (map.containsKey("row") && !(isInteger(map.get("row")) && ((Number) map.get("row")).longValue() >= 0)) {
			errors.add(where + ": row must be an integer from 0");
		}
		var columns = resultOf(where, Map.of("ref", map.get("ref")), results, errors);
		if (columns.isPresent() && !columns.get().contains(map.get("column"))) {
			errors.add(where + ": no column " + map.get("column") + " in result " + map.get("ref"));
		}
	}

	private static void checkColumns(String where, List<String> wanted, Object dataRef, Map<String, List<String>> results,
	                                 List<String> errors) {
		if (dataRef instanceof Map<?, ?> map && map.get("ref") instanceof String name && results.containsKey(name)) {
			wanted.stream().filter(column -> !results.get(name).contains(column))
					.forEach(column -> errors.add(where + ": no column " + column + " in result " + name));
		}
	}

	private static void checkOptions(String where, Object value, List<String> errors) {
		if (!(value instanceof List<?> options) || options.isEmpty() || options.size() > ComponentLibrary.MAX_OPTIONS) {
			errors.add(where + ": must be a list of 1 to " + ComponentLibrary.MAX_OPTIONS + " options");
			return;
		}
		for (var option : options) {
			if (!(option instanceof Map<?, ?> map) || !java.util.Set.of("label", "text").equals(map.keySet())
					|| !(map.get("label") instanceof String label) || !(map.get("text") instanceof String text)
					|| label.length() > 60 || text.length() > 200) {
				errors.add(where + ": each option is {label up to 60, text up to 200 characters}");
				return;
			}
		}
	}
}
