package org.tunelad.playlist;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of an account's playlists, the most recently changed first. */
@Schema(description = "A page of playlists")
public record PlaylistPage(
		@Schema(description = "The playlists of this page, the most recently changed first") List<PlaylistSummary> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
