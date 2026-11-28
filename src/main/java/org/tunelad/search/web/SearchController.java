package org.tunelad.search.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.track.TrackPage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.tunelad.search.internal.TrackSearch;
import reactor.core.publisher.Mono;

@RestController
@RequiredArgsConstructor
@Tag(name = "Search", description = "Search tracks by words in title or description")
@RequestMapping(value = "api/tracks", produces = {MediaType.APPLICATION_JSON_VALUE, "application/vnd.api+json"})
public class SearchController {

    private final TrackSearch trackSearch;

    private static final int MAX_LIMIT = 100;

    @GetMapping("/search")
    @Operation(summary = "Search tracks",
            description = "Returns a page of the tracks whose title or description contains at least one of the query's "
                    + "words or their variants, case-insensitively, best matches first; every track, newest first, when the query "
                    + "is blank. BREAKING: the answer is a page `{items, nextCursor}`, no longer an array. Pass the nextCursor "
                    + "of a page as `after` to get the following one; nextCursor is null on the last page. A ranked page is "
                    + "addressed by offset, so it may shift when tracks change between two requests. A cursor of the blank "
                    + "list does not fit a ranked one, nor the reverse. Results are eventually consistent: a track becomes "
                    + "searchable within a few seconds of its upload completing.")
    @ApiResponse(responseCode = "200", description = "The page of tracks")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor of this list", content = @Content)
    public Mono<TrackPage> search(
            @Parameter(description = "Words to look for; blank returns every track", example = "reel")
            @RequestParam("q") String q,
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return trackSearch.search(q, after, limit);
    }
}
