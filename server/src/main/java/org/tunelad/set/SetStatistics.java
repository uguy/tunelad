package org.tunelad.set;

import reactor.core.publisher.Flux;

import java.util.Collection;

/**
 * What other modules may ask of the Sets in aggregate. Read-only. Tunes are known by id only: names are read through
 * {@link org.tunelad.tune.TuneCatalog}. Every {@code limit} is clamped to 1 to 50.
 */
public interface SetStatistics {

	/** The Tunes in the most Sets, counting each Set once, the biggest first, then by Tune id. */
	Flux<TuneSetCount> mostPlayedTunes(int limit);

	/** The ordered pairs of Tunes played one right after the other, counted per distinct Set, the biggest first, then by ids. */
	Flux<TunePairCount> tunePairs(int limit);

	/** The Sets that contain all of these Tunes, newest first, with their Tunes in order. Empty for no Tune id. */
	Flux<SetDTO> setsContaining(Collection<String> tuneIds, int limit);
}
