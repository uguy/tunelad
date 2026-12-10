package org.tunelad.explore;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

/** One component of a layout, from the fixed component library. */
@Schema(description = "A component of the layout tree")
public record LayoutNode(
		@Schema(description = "A component of the library, such as Stack, BarChart or DataTable") String type,
		@Schema(description = "The component's properties; figures are literal values") Map<String, Object> props,
		List<LayoutNode> children) {

	/** Absent properties and children are empty, never null. */
	public LayoutNode {
		props = props == null ? Map.of() : Map.copyOf(props);
		children = children == null ? List.of() : List.copyOf(children);
	}

	public static LayoutNode of(String type, Map<String, Object> props, LayoutNode... children) {
		return new LayoutNode(type, props, List.of(children));
	}
}
