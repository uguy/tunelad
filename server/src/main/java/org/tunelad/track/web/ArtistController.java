package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.annotation.JsonCreator;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistPage;
import org.tunelad.track.TrackPage;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.internal.ArtistMembership;
import org.tunelad.track.internal.ArtistPhotos;
import org.tunelad.track.internal.ArtistQueries;
import org.tunelad.track.internal.DefaultArtistService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@RequiredArgsConstructor
@RestController
@Tag(name = "Artists", description = "Musicians and bands")
@RequestMapping(value = "api/artists", produces = MediaType.APPLICATION_JSON_VALUE)
public class ArtistController {

    private final DefaultArtistService service;

    private final ArtistQueries queries;

    private final ArtistMembership membership;

    private final ArtistPhotos photos;

    private final CurrentAccount currentAccount;

    @Schema(description = "An artist's new kind")
    public record KindEdit(
            @Schema(description = "musician, band, or null to leave the artist unclassified", nullable = true, example = "band")
            ArtistKind kind) {
    }

    @Schema(description = "An artist's new name")
    public record NameEdit(
            @Schema(description = "The name, trimmed; not blank, at most 200 characters, and no other artist's name ignoring case and surrounding whitespace",
                    requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 200, example = "Lúnasa")
            String name) {
    }

    @Schema(description = "The new members of a band")
    public record MembersEdit(
            @ArraySchema(arraySchema = @Schema(description = "The musicians, each a name or an object with the years of the membership; "
                    + "a name is matched like an artist name and created on first use", example = "[\"Paul Brock\", {\"name\": \"Michael McGoldrick\", \"from\": 2003, \"until\": 2008}]"),
                    schema = @Schema(oneOf = {String.class, MemberEdit.class}))
            List<MemberEdit> members) {
    }

    @Schema(description = "A member of a band with the years of the membership; sent as a plain name when there are none")
    public record MemberEdit(
            @Schema(description = "The musician's name", example = "Michael McGoldrick") String name,
            @Schema(description = "The year the membership started", nullable = true, example = "2003") Integer from,
            @Schema(description = "The year it ended; not before `from`", nullable = true, example = "2008") Integer until) {

        /** A plain name, as the API accepted before years. */
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static MemberEdit named(String name) {
            return new MemberEdit(name, null, null);
        }

        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public MemberEdit {
        }
    }

    @Schema(description = "The new bands of a musician")
    public record BandsEdit(
            @ArraySchema(arraySchema = @Schema(description = "The bands, each with the years of the membership; a name is matched like an artist name "
                    + "and created on first use", example = "[{\"name\": \"Lúnasa\", \"from\": 2003, \"until\": 2008}, {\"name\": \"Capercaillie\"}]"))
            List<BandEdit> bands) {
    }

    @Schema(description = "A band a musician belongs to, with the years of the membership")
    public record BandEdit(
            @Schema(description = "The band's name", requiredMode = Schema.RequiredMode.REQUIRED, example = "Lúnasa") String name,
            @Schema(description = "The year the membership started", nullable = true, example = "2003") Integer from,
            @Schema(description = "The year it ended; not before `from`", nullable = true, example = "2008") Integer until) {
    }

    @Schema(description = "The details of an artist; every field that is absent or blank is cleared")
    public record ProfileEdit(
            @Schema(description = "Where the artist is from", nullable = true, example = "Manchester") String origin,
            @Schema(description = "The year the artist started, 1000 to the current year", nullable = true, example = "1990") Integer activeSince,
            @Schema(description = "The instruments played, unique ignoring case", nullable = true, example = "[\"flute\", \"uilleann pipes\"]") List<String> instruments,
            @Schema(description = "A biography", nullable = true) String bio,
            @Schema(description = "An http or https URL", nullable = true, example = "https://example.org") String website) {
    }

    private static final int MAX_LIMIT = 100;

    @GetMapping
    @Operation(summary = "Find artists",
            description = "Returns a page of artists, without authentication, each with its kind, instruments, origin, counts of tracks, albums and tunes, "
                    + "and `completeness` (the share of kind, instruments, origin, activeSince and bio that are set). Sorted by `sort`, "
                    + "most first for the counts, then by name; pass the nextCursor of a page as `after` to get the following one "
                    + "(nextCursor is null on the last page). Members, bands and top tunes are left empty: ask for the artist.")
    @ApiResponse(responseCode = "200", description = "The page of artists")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, a kind or sort that is not one listed, or an after that is not a cursor for this sort", content = @Content)
    public Mono<ArtistPage> list(
            @Parameter(description = "Words the name contains, ignoring case") @RequestParam(required = false) String q,
            @Parameter(description = "`musician`, `band`, or `none` for the artists not yet classified") @RequestParam(required = false) String kind,
            @Parameter(description = "An instrument the artist plays, ignoring case") @RequestParam(required = false) String instrument,
            @Parameter(description = "When true, only the artists whose completeness is under one half") @RequestParam(defaultValue = "false") boolean needsInfo,
            @Parameter(description = "`tracks` (the default), `albums`, `tunes` or `name`") @RequestParam(required = false) String sort,
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page, for the same filters and sort; omit for the first page") @RequestParam(required = false) String after) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return queries.findPage(q, kind, instrument, needsInfo, sort, after, limit);
    }

    @GetMapping("{id}/albums")
    @Operation(summary = "Find the albums of an artist",
            description = "Returns the artist's albums, newest release first (those without a date last), then by title, without their tracks. No authentication needed.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The albums, possibly none"),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content)
    })
    public Flux<AlbumDTO> albums(@Parameter(description = "Artist ID", required = true) @PathVariable String id) {
        return queries.albums(id);
    }

    @GetMapping("{id}/tracks")
    @Operation(summary = "Find the tracks of an artist",
            description = "Returns a page of the artist's tracks, most recent first (by creation time, then id), each with its performances. "
                    + "Pass the nextCursor of a page as `after` to get the following one; nextCursor is null on the last page. No authentication needed.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The page of tracks"),
            @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content)
    })
    public Mono<TrackPage> tracks(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                  @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
                                  @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return queries.tracks(id, after, limit);
    }

    @GetMapping("{id}")
    @Operation(summary = "Find an artist by ID",
            description = "Returns the artist with its kind, details (origin, year, instruments, bio, website, photo) and where each comes from, "
                    + "its counts of tracks, albums and tunes, its completeness and the (at most ten) tunes it plays in most tracks; "
                    + "a band lists its members and a musician the bands it belongs to, with the years")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Artist found", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content)
    })
    public Mono<ArtistDTO> get(@Parameter(description = "Artist ID", required = true) @PathVariable String id) {
        return queries.find(id);
    }

    @PutMapping(value = "{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Classify an artist",
            description = "Sets the artist as a musician or a band, or unclassified with a null kind. Any account may do it. "
                    + "An artist that has members cannot become a musician or unclassified, and a musician that belongs to a band cannot become a band. "
                    + "An absent kind counts as null; the name is changed by `PUT /api/artists/{id}/name`.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Artist updated", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "The artist has members or belongs to a band, which its new kind does not allow", content = @Content)
    })
    public Mono<ArtistDTO> setKind(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                   @RequestBody KindEdit edit) {
        return authenticated().then(Mono.defer(() -> membership.setKind(id, edit.kind())));
    }

    @PutMapping(value = "{id}/name", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Rename an artist",
            description = "Sets the artist's name, trimmed. Its tracks, albums and search results show the new name, and live clients hear of it. "
                    + "The artist may keep its own name or change only its case or spacing; another artist's name, ignoring case and surrounding whitespace, "
                    + "is refused. The kind and details are not touched. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Artist renamed", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "400", description = "A blank name, or one longer than 200 characters", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "Another artist already has this name", content = @Content)
    })
    public Mono<ArtistDTO> rename(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                  @RequestBody NameEdit edit) {
        return authenticated().then(Mono.defer(() -> service.rename(id, edit.name())));
    }

    @PutMapping(value = "{id}/members", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Replace the members of a band",
            description = "Each member is a name or an object `{name, from, until}` with optional years; a name is matched ignoring case and surrounding whitespace and created on first use; every member becomes a musician. "
                    + "Blank names are ignored and duplicates count once. Any account may do it; a musician's bands are set from its side by `PUT /api/artists/{id}/bands`.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Members replaced", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "400", description = "The band is named among its own members, or a year is invalid or an `until` is before its `from`", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "The artist is not a band, or a name is that of a band", content = @Content)
    })
    public Mono<ArtistDTO> setMembers(@Parameter(description = "Artist ID of the band", required = true) @PathVariable String id,
                                      @RequestBody MembersEdit edit) {
        return authenticated().then(Mono.defer(() -> membership.replaceMembers(id, edit.members() == null ? List.of()
                : edit.members().stream().map(member -> member == null ? null
                        : new ArtistMembership.MemberInput(member.name(), member.from(), member.until())).toList())));
    }

    @PutMapping(value = "{id}/bands", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Replace the bands of a musician",
            description = "The musician's side of `PUT /api/artists/{id}/members`: the list replaces every band the artist belongs to (an empty list leaves none), "
                    + "each `{name, from, until}` with optional years. A name is matched ignoring case and surrounding whitespace and created on first use; "
                    + "every band named becomes a band, and an unclassified artist becomes a musician once it has a band. "
                    + "The other members of those bands stay, and the years of a membership kept are replaced. Blank names are ignored and duplicates count once. "
                    + "The artist and each band it joins, leaves or whose years change are announced to live clients. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Bands replaced; the artist lists them", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "400", description = "The artist is named among its own bands, or a year is invalid or an `until` is before its `from`", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "The artist is a band, or a name is that of a musician", content = @Content)
    })
    public Mono<ArtistDTO> setBands(@Parameter(description = "Artist ID of the musician", required = true) @PathVariable String id,
                                    @RequestBody BandsEdit edit) {
        return authenticated().then(Mono.defer(() -> membership.replaceBands(id, edit.bands() == null ? List.of()
                : edit.bands().stream().map(band -> band == null ? null
                        : new ArtistMembership.BandInput(band.name(), band.from(), band.until())).toList())));
    }

    @PutMapping(value = "{id}/profile", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Set the details of an artist",
            description = "Replaces the origin, year, instruments, bio and website at once: an absent or blank field is cleared. "
                    + "Each value becomes declared (`detailSources`). The photo is not touched. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Details replaced", content = @Content(schema = @Schema(implementation = ArtistDTO.class))),
            @ApiResponse(responseCode = "400", description = "A year out of range or a website that is not an http or https URL", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content)
    })
    public Mono<ArtistDTO> setProfile(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                      @RequestBody ProfileEdit edit) {
        return authenticated().then(Mono.defer(() -> service.setDetails(id, edit.origin(), edit.activeSince(), edit.instruments(),
                edit.bio(), edit.website())));
    }

    @PutMapping("{id}/photo")
    @Operation(summary = "Set the photo of an artist",
            description = "The image is the request body: JPEG, PNG or WebP, at most 2 MB, its type checked from its bytes and not from "
                    + "the content type sent. The photo becomes declared and is served by `GET /api/artists/{id}/photo`. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = {
                    @Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png"), @Content(mediaType = "image/webp")}))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Photo stored"),
            @ApiResponse(responseCode = "400", description = "Not an image, or of another type than JPEG, PNG or WebP", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content),
            @ApiResponse(responseCode = "413", description = "The image is larger than 2 MB", content = @Content)
    })
    public Mono<ResponseEntity<Void>> setPhoto(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                               ServerHttpRequest request) {
        return authenticated().then(Mono.defer(() -> ImageUpload.read(request)))
                .flatMap(image -> photos.setPhoto(id, image.bytes(), image.contentType()))
                .then(Mono.fromSupplier(() -> ResponseEntity.noContent().<Void>build()));
    }

    @DeleteMapping("{id}/photo")
    @Operation(summary = "Remove the photo of an artist",
            description = "Deletes the photo and its stored image; the artist keeps no source for it. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Photo removed, or there was none"),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Artist not found", content = @Content)
    })
    public Mono<ResponseEntity<Void>> removePhoto(@Parameter(description = "Artist ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> photos.removePhoto(id)))
                .then(Mono.fromSupplier(() -> ResponseEntity.noContent().<Void>build()));
    }

    /** Security only lets authenticated requests through: the error guards against a misconfiguration. */
    private Mono<AccountRef> authenticated() {
        return currentAccount.get()
                .switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }
}
