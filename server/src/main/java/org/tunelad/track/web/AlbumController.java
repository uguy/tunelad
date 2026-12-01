package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.AlbumPage;
import org.tunelad.track.internal.AlbumService;
import reactor.core.publisher.Mono;

import java.net.URI;

@RequiredArgsConstructor
@RestController
@Tag(name = "Albums", description = "Releases by one artist, with their tracks in order")
@RequestMapping(value = "api/albums", produces = MediaType.APPLICATION_JSON_VALUE)
public class AlbumController {

    private static final int MAX_LIMIT = 100;

    private final AlbumService service;

    private final CurrentAccount currentAccount;

    @GetMapping
    @Operation(summary = "Find albums",
            description = "Returns a page of the albums ordered by title, without their tracks. BREAKING: the answer is a page "
                    + "`{items, nextCursor}`, no longer an array. Pass the nextCursor of a page as `after` to get the following "
                    + "one; nextCursor is null on the last page.")
    @ApiResponse(responseCode = "200", description = "The page of albums")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor", content = @Content)
    public Mono<AlbumPage> list(
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after) {
        if (limit < 1 || limit > MAX_LIMIT) {
            return Mono.error(new BadRequestException("limit must be between 1 and " + MAX_LIMIT));
        }
        return service.findPage(after, limit);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Create an album",
            description = "Creates an album by an artist, found by name or created unclassified. The title and the artist are required.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Album created",
                    headers = @Header(name = HttpHeaders.LOCATION, description = "The album's URL, `/api/albums/{id}`"),
                    content = @Content(schema = @Schema(implementation = AlbumDTO.class))),
            @ApiResponse(responseCode = "400", description = "The title or the artist is missing or blank", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content)
    })
    public Mono<ResponseEntity<AlbumDTO>> create(@Valid @RequestBody AlbumEdit edit) {
        return service.create(edit.title(), edit.artist(), edit.coverUrl(), edit.releaseDate())
                .map(album -> ResponseEntity.created(URI.create("/api/albums/" + album.id())).body(album));
    }

    @GetMapping("{id}")
    @Operation(summary = "Find an album by ID", description = "Returns the album with its tracks by position, catalogue tracks included")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Album found", content = @Content(schema = @Schema(implementation = AlbumDTO.class))),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content)
    })
    public Mono<AlbumDTO> get(@Parameter(description = "Album ID", required = true) @PathVariable String id) {
        return service.find(id);
    }

    @PutMapping(value = "{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Edit an album",
            description = "Replaces the title, artist, release date and description: the title and artist are required, an absent date or "
                    + "description is cleared, and every value written becomes declared. The artist is found by name or created. "
                    + "The cover is not touched (see `/cover`). When the title changes, the tracks of the album take it. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Album updated", content = @Content(schema = @Schema(implementation = AlbumDTO.class))),
            @ApiResponse(responseCode = "400", description = "The title or the artist is missing or blank, or the description is too long", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "Another album of that artist has that title", content = @Content)
    })
    public Mono<AlbumDTO> edit(@Parameter(description = "Album ID", required = true) @PathVariable String id,
                               @Valid @RequestBody AlbumUpdate edit) {
        return authenticated().then(Mono.defer(() -> service.update(id, edit.title(), edit.artist(), edit.releaseDate(), edit.description())));
    }

    @DeleteMapping("{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an album",
            description = "Deletes the album and its stored cover. Its tracks with audio stay in the collection with no album; its catalogue "
                    + "tracks (no audio yet) are deleted. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Album deleted", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content)
    })
    public Mono<Void> delete(@Parameter(description = "Album ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> service.delete(id)));
    }

    @PostMapping(value = "{id}/tracks", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Add tracks to an album",
            description = "Appends the tracks to the album in the given order. A track on another album moves here, and that album closes the gap; "
                    + "a track already on this album stays where it is. Every track that moves must be one the account may change (its owner, "
                    + "or an administrator; a catalogue track is open to any account), otherwise the whole request is refused and no track moves. "
                    + "Done in one transaction; `album.changed` is published once per album concerned.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Tracks added", content = @Content),
            @ApiResponse(responseCode = "400", description = "A track id is blank or named twice", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "A track is not the account's to change, or a browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album or track not found", content = @Content)
    })
    public Mono<Void> addTracks(@Parameter(description = "Album ID", required = true) @PathVariable String id,
                                @RequestBody TrackIds edit) {
        return authenticated().flatMap(account -> service.addTracks(id, edit.trackIds(), account));
    }

    @PutMapping(value = "{id}/tracks", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Arrange the tracks of an album",
            description = "Sets the tracks of the album, in this order (positions 1 to n), from `{\"trackIds\": [...]}` or the bare array of ids. "
                    + "A track left out that has audio leaves the album and stays in the collection; a catalogue track left out is deleted; "
                    + "a track listed that is on another album moves here, and that album closes the gap. Reordering the tracks the album has "
                    + "is open to any account; adding or removing a track needs the right to change it (its owner, or an administrator; a "
                    + "catalogue track is open to any account), otherwise the whole request is refused and nothing changes. "
                    + "Done in one transaction; `album.changed` is published once per album concerned.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Tracks arranged", content = @Content),
            @ApiResponse(responseCode = "400", description = "A track id is blank, named twice, or is no track", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "A track that joins or leaves is not the account's to change, or a browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content)
    })
    public Mono<Void> setTracks(@Parameter(description = "Album ID", required = true) @PathVariable String id,
                                @RequestBody TrackIds edit) {
        return authenticated().flatMap(account -> service.setTracks(id, edit.trackIds(), account));
    }

    @PutMapping("{id}/cover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Set the cover of an album",
            description = "The image is the request body: JPEG, PNG or WebP, at most 2 MB, its type checked from its bytes and not from "
                    + "the content type sent. The cover becomes declared (`coverSource`) and is served by `GET /api/albums/{id}/cover`. "
                    + "Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"),
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = {
                    @Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png"), @Content(mediaType = "image/webp")}))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Cover stored", content = @Content),
            @ApiResponse(responseCode = "400", description = "Not an image, or of another type than JPEG, PNG or WebP", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content),
            @ApiResponse(responseCode = "413", description = "The image is larger than 2 MB", content = @Content)
    })
    public Mono<Void> setCover(@Parameter(description = "Album ID", required = true) @PathVariable String id, ServerHttpRequest request) {
        return authenticated().then(Mono.defer(() -> ImageUpload.read(request)))
                .flatMap(image -> service.setCover(id, image.bytes(), image.contentType()));
    }

    @DeleteMapping("{id}/cover")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove the cover of an album",
            description = "Deletes the cover and its stored image; the album shows its generated gradient again and keeps no source for it. Any account may do it.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Cover removed, or there was none", content = @Content),
            @ApiResponse(responseCode = "401", description = "Not authenticated", content = @Content),
            @ApiResponse(responseCode = "403", description = "Browser session request without a valid CSRF token", content = @Content),
            @ApiResponse(responseCode = "404", description = "Album not found", content = @Content)
    })
    public Mono<Void> removeCover(@Parameter(description = "Album ID", required = true) @PathVariable String id) {
        return authenticated().then(Mono.defer(() -> service.removeCover(id)));
    }

    /** Security only lets authenticated requests through: the error guards against a misconfiguration. */
    private Mono<AccountRef> authenticated() {
        return currentAccount.get()
                .switchIfEmpty(Mono.error(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }
}
