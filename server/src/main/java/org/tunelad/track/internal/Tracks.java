package org.tunelad.track.internal;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface Tracks {
	/** A Track and when it was created, which is where a page ends. */
	record Positioned(Track track, java.time.Instant createdAt) {}

	/** When the track was created; empty when there is no such track. */
	Mono<java.time.Instant> createdAt(String id);

	/** Up to {@code limit} Tracks newest first, those after the position (creation time, id) when given. */
	Flux<Positioned> findPage(java.time.Instant afterCreatedAt, String afterId, int limit, boolean reviewOnly);

	/** Like {@link #findPage} for the Tracks of an Artist, catalogue Tracks included. */
	Flux<Positioned> findPageByArtist(String artistId, java.time.Instant afterCreatedAt, String afterId, int limit);

	Mono<Track> save(Track track);

	Mono<Track> findById(String id);

	/** The id of the oldest Track whose audio has this SHA-256, except {@code exceptId}; empty when there is none. */
	Mono<String> findIdByContentHash(String contentHash, String exceptId);

	/** The tracks of the album, ordered by position. */
	Flux<Track> findByAlbumId(String albumId);

	/** The Catalogue Tracks of the Artist, by Album then position. */
	Flux<Track> findCatalogueByArtistId(String artistId);

	/** Like {@link #findById}, locking the track's row until the transaction ends. Needs a transaction. */
	Mono<Track> findByIdForUpdate(String id);

	/** Replaces the track's Performances and nothing else: the track's own row, and its version, are not touched. */
	Mono<Void> savePerformances(Track track);

	/** Every Performance of the Tune across Tracks, ordered by Track title. */
	Flux<org.tunelad.track.TunePerformanceDTO> findPerformancesByTune(String tuneId);

	/** A Track of a Tune and its sort key (lower-cased title), which is where a page ends. */
	record TuneTrackRow(org.tunelad.track.TuneTrackDTO track, String sortKey) {}

	/**
	 * Up to {@code limit} Tracks with a resolved Performance of the Tune, one row per Track (the offset of its first
	 * Performance), by (lower-cased title, id), those after that position when {@code afterId} is given.
	 */
	Flux<TuneTrackRow> findTracksByTune(String tuneId, String afterSortKey, String afterId, int limit);

	/** The tracks with these ids; ids that match no track are ignored, and the order is unspecified. */
	Flux<Track> findAllById(java.util.Collection<String> ids);

	Mono<Void> delete(Track track);
}
