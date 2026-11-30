package org.tunelad.track.internal.db;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.track.internal.Album;
import org.tunelad.track.internal.Albums;
import org.tunelad.track.internal.Artist;
import org.tunelad.track.internal.Artists;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Component
class DbAlbums implements Albums {

    private final R2dbcAlbumRepository repository;

    private final Artists artists;

    private final DatabaseClient client;

    DbAlbums(R2dbcAlbumRepository repository, Artists artists, DatabaseClient client) {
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
    public Flux<Album> findPage(String afterTitle, String afterId, int limit) {
        return hydrate(afterId == null ? repository.findFirstPage(limit) : repository.findPageAfter(afterTitle, afterId, limit));
    }

    @Override
    public Flux<Album> findAllByTune(String tuneId) {
        return hydrate(repository.findAllByTune(tuneId));
    }

    /** Loads the Artists of all the albums with one query. */
    private Flux<Album> hydrate(Flux<Album> found) {
        return found.collectList().flatMapMany(list -> {
            if (list.isEmpty()) {
                return Flux.empty();
            }
            var artistIds = list.stream().map(Album::getArtistId).filter(Objects::nonNull).distinct().toList();
            return artists.findAllById(artistIds).collectMap(Artist::id, Function.identity()).flatMapMany(byId -> {
                list.forEach(album -> album.setArtist(byId.get(album.getArtistId())));
                return Flux.fromIterable(list);
            });
        });
    }
}
