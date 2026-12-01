package org.tunelad.track.internal;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface Albums {

	/** Stores the album, with its Artist, which must be stored already. */
	Mono<Album> save(Album album);

	Mono<Album> findById(String id);

	/** The album of this Artist (null for none) with this title, ignoring case and surrounding whitespace; empty when there is none. */
	Mono<Album> findByArtistAndTitle(String artistId, String title);

	/**
	 * The album of this Artist (null for an Album with no Artist) with this title, ignoring case and surrounding
	 * whitespace, created when there is none. Concurrent calls for the same Artist and title find the same Album.
	 * Needs a transaction.
	 */
	Mono<Album> findOrCreate(Artist artist, String title);

	/**
	 * Sets the cover, the release date and the description found by the source, each only when it is empty or was found by a source in
	 * {@code outranks} (one the finder outranks); a declared value is never changed, and a null value is not set.
	 * Emits whether anything changed.
	 */
	Mono<Boolean> fill(String id, String coverUrl, java.time.LocalDate releaseDate, String description, String source, java.util.Collection<String> outranks);

	/** The albums with a Track that has a resolved Performance of the Tune, ordered by title. */
	Flux<Album> findAllByTune(String tuneId);

	/** Up to {@code limit} albums ordered by (title, id), those after the position when {@code afterId} is not null. */
	Flux<Album> findPage(String afterTitle, String afterId, int limit);

	/** The albums of the Artist, newest release first (those without a date last), then by title. */
	Flux<Album> findAllByArtist(String artistId);
}
