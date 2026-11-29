package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;

/** A Track seen from a Tune it contains: where to hear the Tune, once per Track. */
@Schema(title = "TuneTrack", description = "A track that contains the tune in a resolved performance")
public record TuneTrackDTO(
		String id,
		String title,
		@Schema(description = "The track's artist", nullable = true)
		String artist,
		@Schema(description = "The track's artist id", nullable = true)
		String artistId,
		@Schema(description = "The track's album", nullable = true)
		String album,
		@Schema(description = "The track's album id", nullable = true)
		String albumId,
		@Schema(description = "Where the tune starts in the audio, in seconds; that of the tune's first performance in the track", example = "95.5")
		double startOffsetSeconds,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "True for a catalogue track: no audio yet")
		boolean catalogue
) {
}
