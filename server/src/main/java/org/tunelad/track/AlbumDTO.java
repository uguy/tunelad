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
		List<TrackDTO> tracks,
		@Schema(description = "How many tracks the album has, catalogue tracks included; given in lists too, where `tracks` is empty", example = "8")
		long trackCount,
		@Schema(description = "How many of the album's tracks have audio (are not catalogue tracks); given in lists too", example = "5")
		long playableTrackCount,
		@Schema(description = "The sum of the durations of the album's tracks, in seconds; absent when no track has a known duration; given in lists too", nullable = true, example = "372")
		Integer durationSeconds
) {

	/** An album whose counts are those of the given tracks, for callers that have no counts of their own. */
	public AlbumDTO(String id, String title, String artist, String artistId, String coverUrl, LocalDate releaseDate, String coverSource,
					String releaseDateSource, String description, Map<String, String> detailSources, List<TrackDTO> tracks) {
		this(id, title, artist, artistId, coverUrl, releaseDate, coverSource, releaseDateSource, description, detailSources, tracks,
				tracks.size(), tracks.stream().filter(track -> !Boolean.TRUE.equals(track.catalogue())).count(),
				sumOfDurations(tracks));
	}

	/** The sum of the durations the tracks have; null when none has one. */
	public static Integer sumOfDurations(List<TrackDTO> tracks) {
		var known = tracks.stream().map(TrackDTO::durationSeconds).filter(java.util.Objects::nonNull).toList();
		return known.isEmpty() ? null : known.stream().mapToInt(Integer::intValue).sum();
	}
}
