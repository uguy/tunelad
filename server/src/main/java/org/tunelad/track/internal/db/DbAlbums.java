package org.tunelad.track.internal.db;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.media.AudioDurations;
import org.tunelad.track.internal.Album;
import org.tunelad.track.internal.Albums;
import org.tunelad.track.internal.Artist;
import org.tunelad.track.internal.Artists;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Component
class DbAlbums implements Albums {

    private final R2dbcAlbumRepository repository;

    private final Artists artists;

    private final DatabaseClient client;

    private final AudioDurations durations;

    DbAlbums(R2dbcAlbumRepository repository, Artists artists, DatabaseClient client, AudioDurations durations) {
        this.durations = durations;
        this.repository = repository;
        this.artists = artists;
        this.client = client;
    }

    @Override
    public Mono<Album> save(Album album) {
        if (album.getId() == null || album.getId().isBlank()) {
            album.setId(UUID.randomUUID().toString());
        }
        var artist = album.getArtist();
        album.setArtistId(artist == null ? null : artist.id());
        return repository.save(album).doOnNext(saved -> saved.setArtist(artist));
    }

    @Override
    public Mono<Album> findById(String id) {
        return hydrate(repository.findById(id).flux()).next();
    }

    @Override
    public Mono<Album> findByArtistAndTitle(String artistId, String title) {
        return hydrate(repository.findAllByArtistAndTitle(artistId == null ? "" : artistId, title)).next();
    }

    @Override
    public Mono<Album> findOrCreate(Artist artist, String title) {
        var cleaned = title.strip();
        var artistId = artist == null ? null : artist.id();
        // Two uploads of one folder are tagged at the same time: the lock, held until the transaction ends, makes the
        // second one find the Album the first created
        return client.sql("SELECT pg_advisory_xact_lock(hashtext(:key))")
                .bind("key", "track_albums:" + (artistId == null ? "" : artistId) + ":" + cleaned.toLowerCase(java.util.Locale.ROOT))
                .fetch().rowsUpdated()
                .then(Mono.defer(() -> findByArtistAndTitle(artistId, cleaned)))
                // The unique index is the last word: when another transaction created the Album meanwhile, insert nothing and select it
                .switchIfEmpty(Mono.defer(() -> {
                    var insert = client.sql("INSERT INTO track_albums (id, version, title, artist_id) VALUES (:id, 1, :title, :artist) ON CONFLICT DO NOTHING")
                            .bind("id", UUID.randomUUID().toString()).bind("title", cleaned);
                    insert = artistId == null ? insert.bindNull("artist", String.class) : insert.bind("artist", artistId);
                    return insert.fetch().rowsUpdated().then(Mono.defer(() -> findByArtistAndTitle(artistId, cleaned)));
                }));
    }

    @Override
    public Mono<Boolean> fill(String id, String coverUrl, LocalDate releaseDate, String description, String source, Collection<String> outranks) {
        // Conditional updates: a concurrent run or an Account's edit cannot be overwritten
        var cover = coverUrl == null ? Mono.just(0L) : update("cover_url", "cover_source", id, coverUrl, source, outranks);
        var date = releaseDate == null ? Mono.just(0L) : update("release_date", "release_date_source", id, releaseDate, source, outranks);
        var text = description == null ? Mono.just(0L) : update("description", "description_source", id, description, source, outranks);
        return Mono.zip(cover, date, text).map(changed -> changed.getT1() + changed.getT2() + changed.getT3() > 0);
    }

    private Mono<Long> update(String column, String sourceColumn, String id, Object value, String source, Collection<String> outranks) {
        var replaceable = outranks.isEmpty() ? "" : " OR " + sourceColumn + " IN (:outranks)";
        var spec = client.sql("UPDATE track_albums SET " + column + " = :value, " + sourceColumn + " = :source, version = version + 1 WHERE id = :id AND ("
                        + column + " IS NULL" + replaceable + ")")
                .bind("value", value).bind("source", source).bind("id", id);
        if (!outranks.isEmpty()) {
            spec = spec.bind("outranks", outranks);
        }
        return spec.fetch().rowsUpdated();
    }

    @Override
    public Flux<Album> findPage(String afterTitle, String afterId, int limit) {
        return hydrate(afterId == null ? repository.findFirstPage(limit) : repository.findPageAfter(afterTitle, afterId, limit));
    }

    @Override
    public Flux<Album> findAllByArtist(String artistId) {
        return hydrate(repository.findAllByArtist(artistId));
    }

    @Override
    public Flux<Album> findAllByTune(String tuneId) {
        return hydrate(repository.findAllByTune(tuneId));
    }

    @Override
    public Mono<Void> update(String id, String title, String artistId, LocalDate releaseDate, String description) {
        var spec = client.sql("""
                        UPDATE track_albums SET title = :title, artist_id = :artist,
                            release_date_source = CASE WHEN release_date IS NOT DISTINCT FROM CAST(:date AS DATE) THEN release_date_source ELSE NULL END,
                            release_date = :date,
                            description_source = CASE WHEN description IS NOT DISTINCT FROM CAST(:description AS TEXT) THEN description_source ELSE NULL END,
                            description = :description, version = version + 1
                        WHERE id = :id""")
                .bind("id", id).bind("title", title);
        spec = artistId == null ? spec.bindNull("artist", String.class) : spec.bind("artist", artistId);
        spec = releaseDate == null ? spec.bindNull("date", LocalDate.class) : spec.bind("date", releaseDate);
        spec = description == null ? spec.bindNull("description", String.class) : spec.bind("description", description);
        return spec.then();
    }

    @Override
    public Mono<Void> setCover(String id, String coverUrl) {
        return client.sql("UPDATE track_albums SET cover_url = :url, cover_source = NULL, version = version + 1 WHERE id = :id")
                .bind("url", coverUrl).bind("id", id).then();
    }

    @Override
    public Mono<Void> clearCover(String id) {
        return client.sql("UPDATE track_albums SET cover_url = NULL, cover_source = NULL, version = version + 1 WHERE id = :id")
                .bind("id", id).then();
    }

    @Override
    public Mono<Void> delete(String id) {
        return client.sql("DELETE FROM track_albums WHERE id = :id").bind("id", id).then();
    }

    private record Counts(long tracks, long playable) {
    }

    /** The sum of the known durations of the Tracks of each Album, by Album id; an Album with none known has no entry. */
    private Mono<Map<String, Integer>> durationsOf(java.util.List<String> albumIds) {
        return client.sql("SELECT album_id, id FROM track_tracks WHERE album_id IN (:ids) AND NOT catalogue")
                .bind("ids", albumIds)
                .map(row -> Map.entry(row.get("id", String.class), row.get("album_id", String.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .flatMap(albumByTrack -> durations.durationsOf(albumByTrack.keySet())
                        .map(byTrack -> {
                            var sums = new java.util.HashMap<String, Integer>();
                            byTrack.forEach((track, seconds) -> sums.merge(albumByTrack.get(track), seconds, Integer::sum));
                            return sums;
                        }));
    }

    /** Loads the Artists and the Track counts of all the albums with one query each. */
    private Flux<Album> hydrate(Flux<Album> found) {
        return found.collectList().flatMapMany(list -> {
            if (list.isEmpty()) {
                return Flux.empty();
            }
            var artistIds = list.stream().map(Album::getArtistId).filter(Objects::nonNull).distinct().toList();
            return Mono.zip(artists.findAllById(artistIds).collectMap(Artist::id, Function.identity()),
                            client.sql("SELECT album_id, count(*) AS tracks, count(*) FILTER (WHERE NOT catalogue) AS playable "
                                            + "FROM track_tracks WHERE album_id IN (:ids) GROUP BY album_id")
                                    .bind("ids", list.stream().map(Album::getId).toList())
                                    .map(row -> Map.entry(row.get("album_id", String.class),
                                            new Counts(row.get("tracks", Long.class), row.get("playable", Long.class))))
                                    .all().collectMap(Map.Entry::getKey, Map.Entry::getValue),
                            durationsOf(list.stream().map(Album::getId).toList()))
                    .flatMapMany(loaded -> {
                        list.forEach(album -> {
                            album.setArtist(loaded.getT1().get(album.getArtistId()));
                            var counts = loaded.getT2().get(album.getId());
                            album.setTrackCount(counts == null ? 0 : counts.tracks());
                            album.setPlayableTrackCount(counts == null ? 0 : counts.playable());
                            album.setDurationSeconds(loaded.getT3().get(album.getId()));
                        });
                        return Flux.fromIterable(list);
                    });
        });
    }
}
