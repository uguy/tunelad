package org.tunelad.explore.internal;

import java.util.List;
import java.util.Optional;

/** The typed table a query answers: cells are text or numbers. */
public record QueryResult(List<String> columns, List<Row> rows) {

	/** A row; {@code href} is the UI path of the Tune, Set or Artist it stands for, so that a row can be linked. */
	public record Row(List<Object> cells, Optional<String> href) {

		public static Row of(Object... cells) {
			return new Row(List.of(cells), Optional.empty());
		}

		public static Row linked(String href, Object... cells) {
			return new Row(List.of(cells), Optional.of(href));
		}
	}
}
