package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.tunelad.track.TrackService;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/** Served by the track module, which knows the Tracks: the set module cannot depend on it. */
@RequiredArgsConstructor
@RestController
@Tag(name = "Sets")
@RequestMapping(value = "api/sets", produces = MediaType.APPLICATION_JSON_VALUE)
public class SetTrackController {

    private final TrackService service;

    @GetMapping("track-counts")
    @Operation(summary = "Count the tracks of several sets",
            description = "For each requested Set id, the number of tracks that record the set. A set with no track, or unknown, "
                    + "counts 0; no id gives an empty object.")
    @ApiResponse(responseCode = "200", description = "A JSON object mapping each requested id to its count")
    @ApiResponse(responseCode = "400", description = "More than 100 distinct ids", content = @Content)
    public Mono<Map<String, Long>> trackCounts(
            @Parameter(description = "Set ID, repeated: `id=a&id=b`; at most 100") @RequestParam(name = "id", required = false) List<String> ids) {
        return service.countTracksBySets(ids == null ? List.of() : ids);
    }
}
