package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of Artists, in the order of the requested sort. */
@Schema(description = "A page of artists")
public record ArtistPage(
		@Schema(description = "The artists of this page, without their members, bands or top tunes") List<ArtistDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
