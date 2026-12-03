package org.tunelad.track.internal.db;

import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import org.springframework.data.r2dbc.repository.Query;
import org.tunelad.track.internal.Album;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface R2dbcAlbumRepository extends ReactiveCrudRepository<Album, String> {

	@Query("SELECT * FROM track_albums ORDER BY title, id LIMIT :limit")
	Flux<Album> findFirstPage(int limit);

	@Query("SELECT * FROM track_albums WHERE (title, id) > (:title, :id) ORDER BY title, id LIMIT :limit")
	Flux<Album> findPageAfter(String title, String id, int limit);

	@Query("""
			SELECT DISTINCT a.* FROM track_albums a
				JOIN track_tracks t ON t.album_id = a.id
				JOIN track_performances p ON p.track_id = t.id
			WHERE p.tune_id = :tuneId
			ORDER BY a.title, a.id""")
	Flux<Album> findAllByTune(String tuneId);

	/** The albums of the Artist ({@code ""} for none) with this title, ignoring case and surrounding whitespace. */
	@Query("SELECT * FROM track_albums WHERE coalesce(artist_id, '') = :artistId AND lower(btrim(title)) = lower(btrim(:title)) ORDER BY id")
	Flux<Album> findAllByArtistAndTitle(String artistId, String title);

	@Query("SELECT * FROM track_albums WHERE artist_id = :artistId ORDER BY release_date DESC NULLS LAST, lower(title), id")
	Flux<Album> findAllByArtist(String artistId);
}
