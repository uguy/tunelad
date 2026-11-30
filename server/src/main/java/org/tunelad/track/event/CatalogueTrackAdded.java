package org.tunelad.track.event;

import org.tunelad.track.TrackDTO;

import java.time.Instant;

/**
 * A Catalogue Track was put on an Album. It is not a {@link NewTrackSaved}: it has no audio to analyse or tag, so
 * only the listeners that show or find Tracks hear of it.
 *
 * @param track     the Catalogue Track as it was stored
 * @param createdAt when the Track was created; null when the publisher does not know it
 */
public record CatalogueTrackAdded(TrackDTO track, Instant createdAt) {

	public CatalogueTrackAdded(TrackDTO track) {
		this(track, null);
	}

	/** The id of the track, for listeners that only need to tell which one. */
	public String trackId() {
		return track.id();
	}
}
