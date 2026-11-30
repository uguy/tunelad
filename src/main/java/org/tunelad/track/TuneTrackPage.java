package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of the Tracks of a Tune, by title. */
@Schema(description = "A page of the tracks that contain a tune")
public record TuneTrackPage(
		@Schema(description = "The tracks of this page, by title") List<TuneTrackDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
