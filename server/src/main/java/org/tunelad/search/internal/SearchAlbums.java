package org.tunelad.search.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.track.AlbumDTO;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;

/** The search read model of Albums, found by words in their title or Artist. */
@Component
class SearchAlbums {

    private static final String COLUMNS = "id, title, artist, cover_url, release_date";

    private final DatabaseClient client;

    SearchAlbums(DatabaseClient client) {
        this.client = client;
    }

    /** Stores the album, replacing any copy with the same id. */
    Mono<Void> save(AlbumDTO album) {
        var spec = client.sql("""
                INSERT INTO search_albums (id, title, artist, artist_id, cover_url, release_date)
                VALUES (:id, :title, :artist, :artistId, :coverUrl, :releaseDate)
                ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, artist = EXCLUDED.artist, artist_id = EXCLUDED.artist_id,
                    cover_url = EXCLUDED.cover_url, release_date = EXCLUDED.release_date""")
                .bind("id", album.id()).bind("title", album.title());
        spec = album.artist() == null ? spec.bindNull("artist", String.class) : spec.bind("artist", album.artist());
        spec = album.artistId() == null ? spec.bindNull("artistId", String.class) : spec.bind("artistId", album.artistId());
        spec = album.coverUrl() == null ? spec.bindNull("coverUrl", String.class) : spec.bind("coverUrl", album.coverUrl());
        spec = album.releaseDate() == null ? spec.bindNull("releaseDate", LocalDate.class)
                : spec.bind("releaseDate", album.releaseDate());
        return spec.then();
    }

    /** Gives the Artist's Albums its new name; emits how many copies changed. */
    Mono<Long> renameArtist(String artistId, String name) {
        return client.sql("UPDATE search_albums SET artist = :name WHERE artist_id = :artistId AND artist IS DISTINCT FROM :name")
                .bind("name", name).bind("artistId", artistId)
                .fetch().rowsUpdated();
    }

    Mono<SearchAlbum> findById(String id) {
        return client.sql("SELECT " + COLUMNS + " FROM search_albums WHERE id = :id").bind("id", id)
                .map(SearchAlbums::toAlbum).one();
    }

    Mono<Void> delete(String id) {
        return client.sql("DELETE FROM search_albums WHERE id = :id").bind("id", id).then();
    }

    Mono<Void> deleteAll() {
        return client.sql("DELETE FROM search_albums").then();
    }

    /** An album and its lower-cased title, which is where a page of every album ends. */
    record Positioned(SearchAlbum album, String sortTitle) {}

    /** Up to {@code limit} albums by (lower(title), id), those after the cursor when given. */
    Flux<Positioned> findPage(AlbumSearchCursor.Keyset after, int limit) {
        var spec = client.sql("SELECT " + COLUMNS + ", lower(title) AS sort_title FROM search_albums"
                        + (after == null ? "" : " WHERE (lower(title), id) > (:title, :id)")
                        + " ORDER BY lower(title), id LIMIT :limit")
                .bind("limit", limit);
        if (after != null) {
            spec = spec.bind("title", after.title()).bind("id", after.id());
        }
        return spec.map(row -> new Positioned(toAlbum(row), row.get("sort_title", String.class))).all();
    }

    /** Up to {@code limit} of the albums matching any of the words (or their variants), best matches first, after {@code offset} of them. */
    Flux<SearchAlbum> findByWords(List<String> words, int offset, int limit) {
        return client.sql("SELECT " + COLUMNS + """
                        , ts_rank(search_vector, query) AS rank
                        FROM search_albums, websearch_to_tsquery('english', :query) AS query
                        WHERE search_vector @@ query
                        ORDER BY rank DESC, id
                        LIMIT :limit OFFSET :offset""")
                .bind("query", String.join(" or ", words))
                .bind("limit", limit).bind("offset", offset)
                .map(SearchAlbums::toAlbum)
                .all();
    }

    private static SearchAlbum toAlbum(io.r2dbc.spi.Readable row) {
        return new SearchAlbum(row.get("id", String.class), row.get("title", String.class),
                row.get("artist", String.class), row.get("cover_url", String.class),
                row.get("release_date", LocalDate.class));
    }
}
