package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** One page of Albums, by title. */
@Schema(description = "A page of albums")
public record AlbumPage(
		@Schema(description = "The albums of this page, by title, without their tracks") List<AlbumDTO> items,
		@Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor
) {}
