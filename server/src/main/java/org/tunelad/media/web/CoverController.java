package org.tunelad.media.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.media.CoverStore;
import reactor.core.publisher.Mono;

import java.time.Duration;

/** Serves the cover images the app copied for Albums, under the Album URL they are keyed by. */
@RequiredArgsConstructor
@RestController
@Tag(name = "Media", description = "Stored audio and playback")
@RequestMapping("api/albums")
public class CoverController {

    private final CoverStore covers;

    @GetMapping("{id}/cover")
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
