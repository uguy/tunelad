package org.tunelad.search.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;

/** The search read model: tracks as {@link SearchTrack}s, found by words in their title or description. */
@Component
class SearchTracks {

    private static final String COLUMNS = "id, title, description, artist, artist_id, album, format, owner_id, owner_display_name, catalogue, album_id, album_position";

    private final DatabaseClient client;

    SearchTracks(DatabaseClient client) {
        this.client = client;
    }

    /** Stores the track, replacing any copy with the same id. */
    Mono<Void> save(SearchTrack track) {
        return save(track, null);
    }

    /**
     * Stores the track, replacing any copy with the same id. The creation time is kept from the first copy; a new copy
     * takes {@code createdAt}, or the time it is stored when that is null.
     */
    Mono<Void> save(SearchTrack track, Instant createdAt) {
        var owner = track.owner();
        var spec = client.sql("""
                INSERT INTO search_tracks (id, title, description, artist, artist_id, album, format, owner_id, owner_display_name,
                    catalogue, album_id, album_position, created_at)
                VALUES (:id, :title, :description, :artist, :artistId, :album, :format, :ownerId, :ownerDisplayName,
                    :catalogue, :albumId, :albumPosition, coalesce(:createdAt, clock_timestamp()))
                ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description,
                    artist = EXCLUDED.artist, artist_id = EXCLUDED.artist_id, album = EXCLUDED.album, format = EXCLUDED.format,
                    owner_id = EXCLUDED.owner_id, owner_display_name = EXCLUDED.owner_display_name, catalogue = EXCLUDED.catalogue,
                    album_id = EXCLUDED.album_id, album_position = EXCLUDED.album_position""")
                .bind("id", track.id()).bind("catalogue", track.catalogue());
        spec = bind(spec, "title", track.title());
        spec = bind(spec, "description", track.description());
        spec = bind(spec, "artist", track.artist());
        spec = bind(spec, "artistId", track.artistId());
        spec = bind(spec, "album", track.album());
        spec = bind(spec, "format", track.format() == null ? null : track.format().name());
        spec = bind(spec, "ownerId", owner == null ? null : owner.id());
        spec = bind(spec, "ownerDisplayName", owner == null ? null : owner.displayName());
        spec = createdAt == null ? spec.bindNull("createdAt", Instant.class) : spec.bind("createdAt", createdAt);
        spec = bind(spec, "albumId", track.albumId());
        spec = track.albumPosition() == null ? spec.bindNull("albumPosition", Integer.class)
                : spec.bind("albumPosition", track.albumPosition());
        return spec.then();
    }

    /** Gives the Artist's Tracks its new name; emits the ids of the copies that changed. */
    Flux<String> renameArtist(String artistId, String name) {
        return client.sql("UPDATE search_tracks SET artist = :name WHERE artist_id = :artistId AND artist IS DISTINCT FROM :name RETURNING id")
                .bind("name", name).bind("artistId", artistId)
                .map(row -> row.get("id", String.class))
                .all();
    }

    Mono<Void> saveAll(List<SearchTrack> tracks) {
        return Flux.fromIterable(tracks).concatMap(this::save).then();
    }

    Mono<SearchTrack> findById(String id) {
        return client.sql("SELECT " + COLUMNS + " FROM search_tracks WHERE id = :id").bind("id", id)
                .map(SearchTracks::toTrack).one();
    }

    Mono<Boolean> existsById(String id) {
        return findById(id).hasElement();
    }

    Mono<Long> count() {
        return client.sql("SELECT count(*) AS n FROM search_tracks").map(row -> row.get("n", Long.class)).one();
    }

    Mono<Void> deleteAll() {
        return client.sql("DELETE FROM search_tracks").then();
    }

    /** Idempotent: deleting a copy that is already gone does nothing. */
    Mono<Void> deleteById(String id) {
        return client.sql("DELETE FROM search_tracks WHERE id = :id").bind("id", id).then();
    }

    Flux<SearchTrack> findAll() {
        return client.sql("SELECT " + COLUMNS + " FROM search_tracks").map(SearchTracks::toTrack).all();
    }

    /** A track and when it was created, which is where a page of every track ends. */
    record Positioned(SearchTrack track, Instant createdAt) {}

    /** Up to {@code limit} tracks, newest first (by creation time, then id), those after the cursor when given. */
    Flux<Positioned> findPage(SearchCursor.Keyset after, int limit) {
        var spec = client.sql("SELECT " + COLUMNS + ", created_at FROM search_tracks"
                        + (after == null ? "" : " WHERE (created_at, id) < (:createdAt, :id)")
                        + " ORDER BY created_at DESC, id DESC LIMIT :limit")
                .bind("limit", limit);
        if (after != null) {
            spec = spec.bind("createdAt", after.createdAt()).bind("id", after.id());
        }
        return spec.map(row -> new Positioned(toTrack(row), row.get("created_at", Instant.class))).all();
    }

    /** Up to {@code limit} of the tracks matching any of the words (or their variants), best matches first, after {@code offset} of them. */
    Flux<SearchTrack> findByWords(List<String> words, int offset, int limit) {
        return client.sql("SELECT " + COLUMNS + """
                        , ts_rank(search_vector, query) AS rank
                        FROM search_tracks, websearch_to_tsquery('english', :query) AS query
                        WHERE search_vector @@ query
                        ORDER BY rank DESC, id
                        LIMIT :limit OFFSET :offset""")
                .bind("query", String.join(" or ", words))
                .bind("limit", limit).bind("offset", offset)
                .map(SearchTracks::toTrack)
                .all();
    }

    private static DatabaseClient.GenericExecuteSpec bind(DatabaseClient.GenericExecuteSpec spec, String name,
                                                          String value) {
        return value == null ? spec.bindNull(name, String.class) : spec.bind(name, value);
    }

    private static SearchTrack toTrack(io.r2dbc.spi.Readable row) {
        var format = row.get("format", String.class);
        var ownerId = row.get("owner_id", String.class);
        var ownerName = row.get("owner_display_name", String.class);
        return new SearchTrack(row.get("id", String.class), row.get("title", String.class),
                row.get("description", String.class), row.get("artist", String.class), row.get("artist_id", String.class),
                row.get("album", String.class), format == null ? null : TrackFormat.valueOf(format),
                ownerId == null && ownerName == null ? null : new TrackOwner(ownerId, ownerName),
                Boolean.TRUE.equals(row.get("catalogue", Boolean.class)), row.get("album_id", String.class),
                row.get("album_position", Integer.class));
    }
}
