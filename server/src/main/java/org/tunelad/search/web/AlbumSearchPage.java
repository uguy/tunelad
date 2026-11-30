package org.tunelad.search.web;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "A page of albums matching a search")
public record AlbumSearchPage(
        @Schema(description = "The albums of this page") List<AlbumSearchResult> items,
        @Schema(description = "Pass as `after` to get the next page; null on the last page", nullable = true) String nextCursor) {
}
