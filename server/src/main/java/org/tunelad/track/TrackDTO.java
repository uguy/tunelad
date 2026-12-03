package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.tunelad.set.SetDTO;

import java.time.Instant;
import java.util.List;

@Schema(title = "Track", description = "Track details")
public record TrackDTO(

		String id,

		@NotBlank(message = "A track needs a title.")
		@Size(min = 1, max = 80)
		String title,
		String artist,
		@Schema(description = "The artist of this track; absent when it has none", nullable = true)
		String artistId,
		String album,
		@Schema(description = "Absent when the track has none", nullable = true)
		String description,
		TrackFormat format,
		TrackOwner owner,
		@Schema(description = "The set this track records; absent for tracks stored before sets existed", nullable = true)
		SetDTO set,
		@Schema(description = "One performance per tune of the set, in order; empty when the track has no set, except for a catalogue track whose listed tunes are not all resolved: it keeps them all")
		List<PerformanceDTO> performances,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "True for a catalogue track: a place on an album with no audio yet, so it has no format and no audio stream")
		Boolean catalogue,
		@Schema(description = "The album this track is on; absent when it is on none", nullable = true)
		String albumId,
		@Schema(description = "The track's place on its album, from 1; absent when it is on no album", nullable = true)
		Integer albumPosition,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "True for a Session recording: declared by the account that uploaded it, never inferred; it is on no album from an album hint")
		Boolean sessionRecording,
		@Schema(description = "When the track was stored (its date added); absent only in search results", nullable = true)
		Instant createdAt,
		@Schema(description = "The length of the track's audio in seconds, known once its waveform is built; absent for a catalogue track and until then", nullable = true, example = "252")
		Integer durationSeconds,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "True when the last identification of this track "
				+ "failed: the analysis service was unreachable, timed out or answered with an error. Its performances keep "
				+ "their states. False again once a re-run starts (`POST /api/tracks/{id}/identification`); an analysis that "
				+ "heard nothing is not a failure (its performances are `nothing_found`). Always false in search results")
		Boolean identificationFailed
) {

	/** Never null: a search result, which does not carry the flags yet, reads as an ordinary track. */
	public TrackDTO {
		catalogue = Boolean.TRUE.equals(catalogue);
		sessionRecording = Boolean.TRUE.equals(sessionRecording);
		identificationFailed = Boolean.TRUE.equals(identificationFailed);
	}

	public TrackDTO(String id, String title, String artist, String artistId, String album, String description,
					TrackFormat format, TrackOwner owner, SetDTO set, List<PerformanceDTO> performances, Boolean catalogue,
					String albumId, Integer albumPosition, Boolean sessionRecording, Instant createdAt, Integer durationSeconds) {
		this(id, title, artist, artistId, album, description, format, owner, set, performances, catalogue, albumId,
				albumPosition, sessionRecording, createdAt, durationSeconds, false);
	}

	public TrackDTO(String id, String title, String artist, String album, String description, TrackFormat format,
					TrackOwner owner, SetDTO set, List<PerformanceDTO> performances, Boolean catalogue, String albumId,
					Integer albumPosition, Boolean sessionRecording) {
		this(id, title, artist, null, album, description, format, owner, set, performances, catalogue, albumId, albumPosition,
				sessionRecording, null, null, false);
	}

	public TrackDTO(String id, String title, String artist, String album, String description, TrackFormat format,
					TrackOwner owner, SetDTO set, List<PerformanceDTO> performances, Boolean catalogue, String albumId,
					Integer albumPosition) {
		this(id, title, artist, null, album, description, format, owner, set, performances, catalogue, albumId, albumPosition, false, null, null, false);
	}

	public TrackDTO(String id, String title, String artist, String album, String description, TrackFormat format,
					TrackOwner owner, SetDTO set, List<PerformanceDTO> performances) {
		this(id, title, artist, null, album, description, format, owner, set, performances, false, null, null, false, null, null, false);
	}
}

