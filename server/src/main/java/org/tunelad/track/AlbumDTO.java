package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** An Album as the API shows it; its Tracks are listed only when it is fetched by id. */
@Schema(title = "Album", description = "A release by one artist (or by none known), with its tracks in order")
public record AlbumDTO(
		String id,
		String title,
		@Schema(description = "The artist's name; absent when the album has no artist (a track named an album but no artist)", example = "Dervish", nullable = true)
		String artist,
		@Schema(description = "The artist's id; absent when the album has no artist", nullable = true)
		String artistId,
		@Schema(description = "Absent when the album has no cover", nullable = true)
		String coverUrl,
		@Schema(description = "Absent when the release date is unknown", nullable = true)
		LocalDate releaseDate,
		@Schema(description = "Provenance of the cover: `declared` when an Account set it, else the id of the source that found it (`thesession`, `wikipedia`); absent when there is no cover", nullable = true, example = "declared")
		String coverSource,
		@Schema(description = "Provenance of the release date: `declared` when an Account set it, else the id of the source that found it (`thesession`, `wikipedia`); absent when the date is unknown", nullable = true, example = "declared")
		String releaseDateSource,
		@Schema(description = "A description of the album; absent when there is none", nullable = true)
		String description,
		@Schema(description = "The source of each detail that has a value, by detail (`description`): `declared` when an Account set it, else the id of the source that found it")
		Map<String, String> detailSources,
		@Schema(description = "The album's tracks by position, catalogue tracks included; empty in a list of albums")
		List<TrackDTO> tracks
) {
}
