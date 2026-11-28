package org.tunelad.favourite.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.favourite.internal.FavouriteService;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.track.TrackPage;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequiredArgsConstructor
@Tag(name = "Favourites", description = "The authenticated user's favourite tracks")
public class FavouriteController {

    private static final int MAX_LIMIT = 100;

    private final FavouriteService favourites;
    private final CurrentAccount currentAccount;

    @PutMapping("api/tracks/{id}/favourite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark a favourite",
            description = "Adds the track to the user's favourites. Idempotent: marking a favourite again changes nothing.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponse(responseCode = "204", description = "The track is a favourite")
    @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
    @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content)
    @ApiResponse(responseCode = "404", description = "No such track", content = @Content)
    public Mono<Void> mark(@PathVariable String id) {
        return account().flatMap(account -> favourites.mark(account, id));
    }

    @DeleteMapping("api/tracks/{id}/favourite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Unmark a favourite",
            description = "Removes the track from the user's favourites. Idempotent: unmarking a track that is not a favourite changes nothing.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponse(responseCode = "204", description = "The track is not a favourite")
    @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
    @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content)
    public Mono<Void> unmark(@PathVariable String id) {
        return account().flatMap(account -> favourites.unmark(account, id));
    }

    @GetMapping(value = "api/me/favourites", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "My favourite tracks",
            description = "Returns a page of the user's favourite tracks, most recently marked first. BREAKING: the answer is a page "
                    + "`{items, nextCursor}`, no longer an array. Pass the nextCursor of a page as `after` to get the following one; "
                    + "nextCursor is null on the last page. Tracks that no longer exist are left out, so a page may hold fewer "
                    + "than `limit` items and still have a nextCursor.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponse(responseCode = "200", description = "The page of the user's favourite tracks")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor", content = @Content)
    @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
    public Mono<TrackPage> list(
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return account().flatMap(account -> favourites.list(account, after, limit));
    }

    @GetMapping(value = "api/me/favourites/ids", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "My favourite ids",
            description = "Returns the ids of every track the user marked, most recently marked first, so a client can show which "
                    + "tracks are favourites without loading them.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponse(responseCode = "200", description = "The ids of the user's favourite tracks",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class))))
    @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content)
    public Mono<java.util.List<String>> ids() {
        return account().flatMap(account -> favourites.ids(account).collectList());
    }

    /** The current account: security already answered 401 to anonymous requests, so empty is not expected. */
    private Mono<AccountRef> account() {
        return currentAccount.get().switchIfEmpty(Mono.error(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }
}
