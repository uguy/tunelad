package org.tunelad.track.event;

import org.tunelad.track.ArtistDTO;

/** An Artist's details, kind, members or photo changed; carries the Artist as it now is. */
public record ArtistChanged(ArtistDTO artist) {

	/** The id of the Artist, for listeners that only need to tell which one. */
	public String artistId() {
		return artist.id();
	}
}
