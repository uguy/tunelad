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

	/** The tracks of the album, ordered by position (those with none last, by age). */
	Flux<Track> findByAlbumId(String albumId);

	/** The Catalogue Tracks of the Artist, by Album then position. */
	Flux<Track> findCatalogueByArtistId(String artistId);

	/** Like {@link #findById}, locking the track's row until the transaction ends. Needs a transaction. */
	Mono<Track> findByIdForUpdate(String id);

	/** Replaces the track's Performances and nothing else: the track's own row, and its version, are not touched. */
	Mono<Void> savePerformances(Track track);

	/**
	 * Marks the track's last Identification as failed or not, without touching its version. Emits whether that changed
	 * anything: false when the track was already so, or is gone.
	 */
	Mono<Boolean> markIdentificationFailed(String trackId, boolean failed);

	/** Every Performance of the Tune across Tracks, ordered by Track title. */
	Flux<org.tunelad.track.TunePerformanceDTO> findPerformancesByTune(String tuneId);

	/** A Track of a Tune and its sort key (lower-cased title), which is where a page ends. */
	record TuneTrackRow(org.tunelad.track.TuneTrackDTO track, String sortKey) {}

	/**
	 * Up to {@code limit} Tracks with a resolved Performance of the Tune, one row per Track (the offset of its first
	 * Performance), by (lower-cased title, id), those after that position when {@code afterId} is given.
	 */
	Flux<TuneTrackRow> findTracksByTune(String tuneId, String afterSortKey, String afterId, int limit);

	/**
	 * For each of these Tunes that has any, the number of distinct Tracks, catalogue Tracks included, with a resolved
	 * Performance of it: what {@link #findTracksByTune} lists. Tunes with no Track are absent.
	 */
	Mono<java.util.Map<String, Long>> countTracksByTune(java.util.Collection<String> tuneIds);

	/** For each of these Sets that has any, the number of Tracks recording it. Sets with no Track are absent. */
	Mono<java.util.Map<String, Long>> countTracksBySet(java.util.Collection<String> setIds);

	/** The tracks with these ids; ids that match no track are ignored, and the order is unspecified. */
	Flux<Track> findAllById(java.util.Collection<String> ids);

	Mono<Void> delete(Track track);

	/** Locks the rows of the tracks with these ids until the transaction ends, in id order; ids that match none are ignored. */
	Mono<Void> lock(java.util.Collection<String> ids);

	/**
	 * Puts exactly these tracks on the Album in this order, at positions 1 to n, whatever Album they were on, and gives
	 * them its title as their album. Tracks of the Album not listed are not touched: the list is the Album's whole order.
	 */
	Mono<Void> place(String albumId, java.util.List<String> trackIds);

	/** Takes the tracks off their Albums, leaving them with no Album, place or album title. */
	Mono<Void> release(java.util.Collection<String> trackIds);

	/** Closes the gaps in the positions of the Album's tracks: 1 to n in their order, tracks with no place last. */
	Mono<Void> renumber(String albumId);

	/** Gives the Album's tracks with audio this album title. */
	Mono<Void> renameAlbum(String albumId, String title);
}
