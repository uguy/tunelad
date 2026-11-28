package org.tunelad.tune;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of Tunes, by name. */
@Schema(description = "A page of tunes")
public record TunePage(
		@Schema(description = "The tunes of this page, by name") List<TuneDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
