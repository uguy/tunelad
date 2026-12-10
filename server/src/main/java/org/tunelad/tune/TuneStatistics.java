package org.tunelad.tune;

import reactor.core.publisher.Flux;

/** What other modules may ask of the Tunes in aggregate. Read-only. */
public interface TuneStatistics {

	/** The Dance types that have Tunes, with their number of Tunes: the biggest first, then by Dance type name. */
	Flux<DanceTypeCount> countByDanceType();

	/** The usual keys of all Tunes, the biggest first, then by key; Tunes with no usual key are left out. */
	Flux<KeyCount> keysDistribution();

	/** The usual keys of the Tunes of this Dance type, ordered like {@link #keysDistribution()}. */
	Flux<KeyCount> keysDistribution(DanceType danceType);

	/**
	 * At most {@code limit} (1 to 50, clamped) Tunes with the text in their name or an alias, ignoring case, by name.
	 * Empty for a blank text.
	 */
	Flux<TuneDTO> findByName(String text, int limit);
}
