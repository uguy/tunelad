package org.tunelad.set;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of Sets, oldest first. */
@Schema(description = "A page of sets")
public record SetPage(
		@Schema(description = "The sets of this page, oldest first") List<SetDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
