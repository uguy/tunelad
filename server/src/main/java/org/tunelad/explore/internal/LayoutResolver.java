package org.tunelad.explore.internal;

import org.tunelad.explore.LayoutNode;
import org.tunelad.explore.internal.ComponentLibrary.Kind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Replaces the refs of a validated layout by the figures they name, so that the browser never receives a ref. */
public final class LayoutResolver {

	private static final String MISSING = "–";

	private LayoutResolver() {
	}

	public static LayoutNode resolve(LayoutNode node, Map<String, QueryResult> results) {
		var spec = ComponentLibrary.find(node.type()).orElseThrow();
		var props = new LinkedHashMap<String, Object>();
		node.props().forEach((name, value) -> {
			var kind = spec.props().get(name).kind();
			if (kind == Kind.REF) {
				props.put(name, table(results.get(refName(value))));
			} else if (kind == Kind.VALUE_REF) {
				props.put(name, cell(results, (Map<?, ?>) value));
			} else {
				props.put(name, value);
			}
		});
		return new LayoutNode(node.type(), props, node.children().stream().map(child -> resolve(child, results)).toList());
	}

	private static String refName(Object ref) {
		return (String) ((Map<?, ?>) ref).get("ref");
	}

	private static Map<String, Object> table(QueryResult result) {
		var rows = new ArrayList<Map<String, Object>>();
		for (var row : result.rows()) {
			var out = new LinkedHashMap<String, Object>();
			out.put("cells", row.cells());
			row.href().ifPresent(href -> out.put("href", href));
			rows.add(out);
		}
		return Map.of("columns", List.copyOf(result.columns()), "rows", rows);
	}

	/** The literal cell, or a dash when the result has no such row (an empty catalogue). */
	private static Object cell(Map<String, QueryResult> results, Map<?, ?> valueRef) {
		var result = results.get((String) valueRef.get("ref"));
		int row = valueRef.get("row") instanceof Number number ? number.intValue() : 0;
		if (row >= result.rows().size()) return MISSING;
		return result.rows().get(row).cells().get(result.columns().indexOf((String) valueRef.get("column")));
	}
}
