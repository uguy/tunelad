package org.tunelad.media.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.media.CoverStore;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Arrays;

/** Serves the cover images the app copied for Albums, under the Album URL they are keyed by. */
@RequiredArgsConstructor
@RestController
@Tag(name = "Media", description = "Stored audio and playback")
@RequestMapping("api")
public class CoverController {

    private final CoverStore covers;

    @GetMapping("artists/{id}/photo")
    @Operation(summary = "Get an artist's photo",
            description = "Returns the photo stored for the artist, with the content type it was stored with (`image/jpeg`, "
                    + "`image/png` or `image/webp`), `X-Content-Type-Options: nosniff` and an `ETag`. 404 when the artist has none.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The photo",
                    content = {@Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png"), @Content(mediaType = "image/webp")}),
            @ApiResponse(responseCode = "304", description = "The photo has not changed since the `ETag` sent", content = @Content),
            @ApiResponse(responseCode = "404", description = "No photo for this artist", content = @Content)
    })
    public Mono<ResponseEntity<byte[]>> photo(@Parameter(description = "Artist ID", required = true) @PathVariable String id,
                                              ServerWebExchange exchange) {
        // The key is the one the track module gives an Artist's photo; no Album id contains a slash, so none can collide
        return covers.find("artist/" + id)
                .switchIfEmpty(Mono.error(new NotFoundException("No photo found for artist: " + id)))
                .map(photo -> {
                    var etag = "\"" + Integer.toHexString(Arrays.hashCode(photo.image())) + "-" + photo.image().length + "\"";
                    var response = ResponseEntity.ok()
                            .contentType(MediaType.parseMediaType(photo.contentType()))
                            .header("X-Content-Type-Options", "nosniff")
                            .eTag(etag)
                            .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic().mustRevalidate());
                    return exchange.checkNotModified(etag)
                            ? ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).<byte[]>build()
                            : response.body(photo.image());
                });
    }

    @GetMapping("albums/{id}/cover")
    @Operation(summary = "Get an album's cover",
            description = "Returns the cover image the app stored for the album, with its content type (`image/jpeg`, "
                    + "`image/png`, `image/webp` or `image/gif`). 404 when the album has no stored cover, including an "
                    + "album whose cover is a link an Account declared.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The cover image",
                    content = {@Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png"),
                            @Content(mediaType = "image/webp"), @Content(mediaType = "image/gif")}),
            @ApiResponse(responseCode = "404", description = "No stored cover for this album", content = @Content)
    })
    public Mono<ResponseEntity<byte[]>> cover(@Parameter(description = "Album ID", required = true) @PathVariable String id) {
        return covers.find(id)
                .switchIfEmpty(Mono.error(new NotFoundException("No cover found for album: " + id)))
                .map(cover -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(cover.contentType()))
                        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                        .body(cover.image()));
    }
}
