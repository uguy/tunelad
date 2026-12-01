package org.tunelad.track.event;

import org.tunelad.infrastructure.Origin;
import org.tunelad.track.ArtistDTO;

/**
 * An Artist was created, or its details, kind, members or photo changed; carries the Artist as it now is and where the
 * change came from.
 */
public record ArtistChanged(ArtistDTO artist, Origin origin) {

	/** The id of the Artist, for listeners that only need to tell which one. */
	public String artistId() {
		return artist.id();
	}
}
