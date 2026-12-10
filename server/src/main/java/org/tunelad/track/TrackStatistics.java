package org.tunelad.track;

import reactor.core.publisher.Flux;

/** What other modules may ask of the Tracks in aggregate. Read-only; Catalogue Tracks have no audio and are never counted. */
public interface TrackStatistics {

	/** The size of the periods {@link #tracksAdded} groups by, in UTC. */
	enum Grain { MONTH, YEAR }

	/** At most {@code limit} (1 to 50, clamped) Artists with Tracks, the biggest first, then by name. */
	Flux<ArtistTrackCount> artistsByTrackCount(int limit);

	/** The Tracks added per period, oldest period first; periods with no Track are left out. */
	Flux<PeriodCount> tracksAdded(Grain grain);
}
