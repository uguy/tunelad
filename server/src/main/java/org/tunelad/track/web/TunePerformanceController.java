package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.TuneTrackPage;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import org.springframework.web.bind.annotation.RequestParam;
import reactor.core.publisher.Mono;
import org.tunelad.track.internal.AlbumService;
import org.tunelad.track.TunePerformanceDTO;
import reactor.core.publisher.Flux;
import java.util.List;
import java.util.Map;

/** Served by the track module, which knows the Performances: the tune module cannot depend on it. */
@RequiredArgsConstructor
@RestController
@Tag(name = "Tunes")
@RequestMapping(value = "api/tunes", produces = MediaType.APPLICATION_JSON_VALUE)
public class TunePerformanceController {

    private final TrackService service;

    private final AlbumService albums;

    @GetMapping("track-counts")
    @Operation(summary = "Count the tracks of several tunes",
            description = "For each requested Tune id, the number of tracks, catalogue tracks included, that contain the tune in a "
                    + "resolved performance (the size of its `tracks` list). A tune never recorded, or unknown, counts 0; no id gives "
                    + "an empty object.")
    @ApiResponse(responseCode = "200", description = "A JSON object mapping each requested id to its count")
    @ApiResponse(responseCode = "400", description = "More than 100 distinct ids", content = @Content)
    public Mono<Map<String, Long>> trackCounts(
            @Parameter(description = "Tune ID, repeated: `id=a&id=b`; at most 100") @RequestParam(name = "id", required = false) List<String> ids) {
        return service.countTracksByTunes(ids == null ? List.of() : ids);
    }

    @GetMapping("{id}/performances")
    @Operation(summary = "Find the performances of a tune",
            description = "Every performance of the tune across tracks, ordered by track title; empty when it was never recorded")
    public Flux<TunePerformanceDTO> performances(@Parameter(description = "Tune ID", required = true) @PathVariable String id) {
        return service.findPerformancesByTune(id);
    }

    @GetMapping("{id}/tracks")
    @Operation(summary = "Find the tracks a tune can be heard in",
            description = "A page `{items, nextCursor}` of the tracks, catalogue tracks included, that contain the tune in a resolved "
                    + "performance, ordered by title (ignoring case) then id. A track appears once, with the start offset of its first "
                    + "performance of the tune. Pass the nextCursor of a page as `after` to get the following one; nextCursor is null "
                    + "on the last page. Empty when the tune was never recorded.")
    @ApiResponse(responseCode = "200", description = "The page of tracks")
    @ApiResponse(responseCode = "400", description = "A limit outside 1 to 100, or an after that is not a cursor", content = @Content)
    public Mono<TuneTrackPage> tracks(
            @Parameter(description = "Tune ID", required = true) @PathVariable String id,
            @Parameter(description = "Page size, 1 to 100") @RequestParam(defaultValue = "50") int limit,
            @Parameter(description = "The nextCursor of the previous page; omit for the first page") @RequestParam(required = false) String after) {
        return Mono.defer(() -> {
            PageLimit.validate(limit);
            return service.findTracksByTune(id, after, limit);
        });
    }

    @GetMapping("{id}/albums")
    @Operation(summary = "Find the albums a tune appears on",
            description = "The albums with a track, catalogue tracks included, that has a resolved performance of the tune, ordered by title and without their tracks; empty when there are none")
    public Flux<AlbumDTO> albums(@Parameter(description = "Tune ID", required = true) @PathVariable String id) {
        return albums.findByTune(id);
    }
}
