package org.tunelad.track.event;

import org.tunelad.track.TrackDTO;

/**
 * A track was saved, with its audio.
 *
 * @param track the track as it was stored
 */
public record NewTrackSaved(TrackDTO track) {

	/** The id of the track, for listeners that only need to tell which one. */
	public String trackId() {
		return track.id();
	}
}
