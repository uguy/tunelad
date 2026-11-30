package org.tunelad.track.internal;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface Albums {

	/** Stores the album, with its Artist, which must be stored already. */
	Mono<Album> save(Album album);

	Mono<Album> findById(String id);

	/** The album of this Artist with this title, ignoring case; empty when there is none. */
	Mono<Album> findByArtistAndTitle(String artistId, String title);

	/**
	 * The album of this Artist with this title, ignoring case, created when there is none. Concurrent calls for the
	 * same Artist and title in transactions find the same Album. Needs a transaction.
	 */
	Mono<Album> findOrCreate(Artist artist, String title);

	/** The albums with a Track that has a resolved Performance of the Tune, ordered by title. */
	Flux<Album> findAllByTune(String tuneId);

	/** Up to {@code limit} albums ordered by (title, id), those after the position when {@code afterId} is not null. */
	Flux<Album> findPage(String afterTitle, String afterId, int limit);
}
