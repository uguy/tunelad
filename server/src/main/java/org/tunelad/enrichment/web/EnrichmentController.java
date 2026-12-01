package org.tunelad.enrichment.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.enrichment.internal.AlbumEnrichment;
import org.tunelad.enrichment.internal.ArtistEnrichment;
import org.tunelad.enrichment.internal.TrackEnrichment;
import org.tunelad.enrichment.internal.TuneEnrichment;
import reactor.core.publisher.Mono;

/** "Search the net": the sources are asked now, for one Album, Artist, Tune or Track, by an Account that asks. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Enrichment", description = "Ask the sources (MusicBrainz, thesession.org, irishtune.info, Wikipedia) for what an entity lacks")
public class EnrichmentController {

    private final AlbumEnrichment albums;

    private final ArtistEnrichment artists;

    private final TuneEnrichment tunes;

    private final TrackEnrichment tracks;

    private final CurrentAccount currentAccount;

    @PostMapping(value = "api/albums/{id}/enrich", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search the net for an album",
            description = "Asks the sources, in their configured order, for the album's track list, the Tunes of each track, its release date and its cover, "
                    + "and answers when they have answered, within `tunelad.enrichment.on-request-timeout` (sources still running then count as unreachable). "
                    + "The found tracks are added as catalogue tracks (no audio) at their positions: a track whose title matches one of the album, or whose position is taken, is not added, "
                    + "and a track with audio is never changed, so running it again adds only what is missing. A catalogue track with no Tunes gets those the sources know for its place. "
                    + "The release date and cover are filled only when empty or found by a lower-priority source; a declared one is kept. "
                    + "irishtune.info's instruments are given to the album's artist or members that have none. `album.changed` is published once after the run.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The summary of the run: `tracksFound`, `tracksAdded`, `tunesAdded`, `filled` (`releaseDate`, `cover`), `sources` (those that gave something) and `unreachable`"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "The album has no artist or no title, or a search for it is running already", content = @Content)
    })
    public Mono<AlbumEnrichment.Summary> album(@Parameter(description = "Album ID", required = true) @PathVariable String id) {
        return authenticated().flatMap(account -> albums.enrich(id, account));
    }

    @PostMapping(value = "api/artists/{id}/enrich", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search the net for an artist",
            description = "Asks the sources for the artist's kind, band members with their years, origin, active-since year, instruments, website and photo, "
                    + "and for a short bio, filling only the empty ones (or those found by a lower-priority source; a declared one is never changed). "
                    + "The photo is copied into the app after the checks of an upload. The bio is a short extract of the Wikipedia article (at most 400 characters ending a sentence, "
                    + "credited by `bioUrl`, source `wikipedia`), else one or two sentences generated from the details (source `generated`, written again when the details change); "
                    + "an artist with no known detail gets none. Answers within `tunelad.enrichment.on-request-timeout`.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The artist as it now is, `filled` (what this run filled) and `unreachable`"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "A search for this artist is running already", content = @Content)
    })
    public Mono<ArtistEnrichment.Result> artist(@Parameter(description = "Artist ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> artists.enrich(id)));
    }

    @PostMapping(value = "api/tunes/{id}/enrich", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search the net for a tune",
            description = "Asks thesession.org (by the tune's id, or a single match on name and dance type) and irishtune.info (its tune search, for the usual key) "
                    + "for the tune's empty author, Reference transcription and usual key. A source with no single match counts as unknown, and a value that is there is never replaced. "
                    + "Answers within `tunelad.enrichment.on-request-timeout`.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The tune as it now is, `filled` (`author`, `abc`, `key`), the `sources` that filled them and `unreachable`"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Tune not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "A search for this tune is running already", content = @Content)
    })
    public Mono<TuneEnrichment.Result> tune(@Parameter(description = "Tune ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> tunes.enrich(id)));
    }

    @PostMapping("api/tracks/{id}/enrich")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Search the net for a track",
            description = "Runs again, in the background, the enrichment that follows an upload (the track's album, artist and tunes), filling only what is empty. "
                    + "Answers at once; the changes are announced by the live events of what they change.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "The enrichment started", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Track not found", content = @Content)
    })
    public Mono<Void> track(@Parameter(description = "Track ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> tracks.start(id)));
    }

    /** Security only lets authenticated requests through: the error guards against a misconfiguration. */
    private Mono<AccountRef> authenticated() {
        return currentAccount.get().switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }
}
