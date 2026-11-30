package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of Tracks, newest first (or, for search and favourites, in their own order). */
@Schema(description = "A page of tracks")
public record TrackPage(
		@Schema(description = "The tracks of this page") List<TrackDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
