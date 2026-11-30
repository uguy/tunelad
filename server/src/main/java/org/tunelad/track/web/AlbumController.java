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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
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
}
