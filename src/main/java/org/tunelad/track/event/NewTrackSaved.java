package org.tunelad.track.event;

import org.tunelad.track.TrackDTO;

import java.time.Instant;

/**
 * A track was saved, with its audio.
 *
 * @param track     the track as it was stored
 * @param createdAt when the Track was created; null when the publisher does not know it
 */
public record NewTrackSaved(TrackDTO track, Instant createdAt) {

	public NewTrackSaved(TrackDTO track) {
		this(track, null);
	}

	/** The id of the track, for listeners that only need to tell which one. */
	public String trackId() {
		return track.id();
	}
}
