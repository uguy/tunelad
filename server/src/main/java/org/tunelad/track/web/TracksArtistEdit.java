package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(title = "TracksArtistEdit", description = "Tracks and the artist to give them")
public record TracksArtistEdit(
		@Schema(description = "The ids of the tracks", example = "[\"a\", \"b\", \"c\"]") List<String> trackIds,
		@Schema(description = "The artist's name; found ignoring case and whitespace, or created", example = "Dervish") String artist) {
}
