package org.tunelad.track.internal.db;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.media.AudioDurations;
import org.tunelad.set.SetCatalog;
import org.tunelad.set.SetDTO;
import org.tunelad.track.TunePerformanceDTO;
import org.tunelad.track.internal.Artist;
import org.tunelad.track.internal.Artists;
import org.tunelad.track.internal.Performance;
import org.tunelad.track.internal.Provenance;
import org.tunelad.track.internal.Track;
import org.tunelad.track.internal.Tracks;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

@Component
class DbTracks implements Tracks {

    private final R2dbcTrackRepository trackRepository;

    private final Artists artists;

    private final SetCatalog sets;

    private final DatabaseClient client;

    private final AudioDurations durations;

    DbTracks(R2dbcTrackRepository trackRepository, Artists artists, SetCatalog sets, DatabaseClient client,
             AudioDurations durations) {
        this.durations = durations;
        this.trackRepository = trackRepository;
        this.artists = artists;
        this.sets = sets;
        this.client = client;
    }

    @Override
    public Mono<java.time.Instant> createdAt(String id) {
        return client.sql("SELECT created_at FROM track_tracks WHERE id = :id").bind("id", id)
                .map(row -> row.get("created_at", java.time.Instant.class)).one();
    }

    @Override
    public Flux<Positioned> findPage(java.time.Instant afterCreatedAt, String afterId, int limit, boolean reviewOnly) {
        return page(null, afterCreatedAt, afterId, limit, reviewOnly);
    }

    @Override
    public Flux<Positioned> findPageByArtist(String artistId, java.time.Instant afterCreatedAt, String afterId, int limit) {
        return page(artistId, afterCreatedAt, afterId, limit, false);
    }

    private Flux<Positioned> page(String artistId, java.time.Instant afterCreatedAt, String afterId, int limit, boolean reviewOnly) {
        var conditions = new java.util.ArrayList<String>();
        if (afterId != null) {
            conditions.add("(created_at, id) < (:createdAt, :id)");
        }
        if (artistId != null) {
            conditions.add("artist_id = :artist");
        }
        if (reviewOnly) {
            conditions.add("NOT session_recording AND NOT catalogue AND (album_id IS NULL OR set_id IS NULL)");
        }
        var spec = client.sql("SELECT id, created_at FROM track_tracks"
                        + (conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions))
                        + " ORDER BY created_at DESC, id DESC LIMIT :limit")
                .bind("limit", limit);
        if (afterId != null) {
            spec = spec.bind("createdAt", afterCreatedAt).bind("id", afterId);
        }
        if (artistId != null) {
            spec = spec.bind("artist", artistId);
        }
        return spec.map(row -> Map.entry(row.get("id", String.class), row.get("created_at", java.time.Instant.class)))
                .all().collectList()
                .flatMapMany(rows -> rows.isEmpty() ? Flux.<Positioned>empty()
                        : hydrate(trackRepository.findAllById(rows.stream().map(Map.Entry::getKey).toList()))
                        .collectMap(Track::getId)
                        .flatMapMany(byId -> Flux.fromIterable(rows)
                                .map(row -> new Positioned(byId.get(row.getKey()), row.getValue()))));
    }

    @Override
    public Flux<Track> findAllById(java.util.Collection<String> ids) {
        return ids.isEmpty() ? Flux.empty() : hydrate(trackRepository.findAllById(ids));
    }

    @Override
    public Flux<TunePerformanceDTO> findPerformancesByTune(String tuneId) {
        return client.sql("""
                        SELECT t.id AS track_id, t.title, a.id AS artist_id, a.name AS artist, a.kind AS artist_kind, p.position, p.start_offset_seconds,
                               p.key, p.notes, p.abc, p.identification
                        FROM track_performances p
                                 JOIN track_tracks t ON t.id = p.track_id
                                 LEFT JOIN track_artists a ON a.id = t.artist_id
                        WHERE p.tune_id = :tune
                        ORDER BY lower(t.title), t.id, p.position""")
                .bind("tune", tuneId)
                .map(row -> new TunePerformanceDTO(row.get("track_id", String.class), row.get("title", String.class),
                        row.get("artist", String.class), row.get("artist_id", String.class),
                        org.tunelad.track.ArtistKind.fromColumn(row.get("artist_kind", String.class)), row.get("position", Integer.class),
                        row.get("start_offset_seconds", BigDecimal.class).doubleValue(),
                        row.get("key", String.class), row.get("notes", String.class), row.get("abc", String.class),
                        org.tunelad.track.IdentificationState.fromColumn(row.get("identification", String.class))))
                .all();
    }

    @Override
    public Flux<TuneTrackRow> findTracksByTune(String tuneId, String afterSortKey, String afterId, int limit) {
        var spec = client.sql("""
                        SELECT * FROM (
                            SELECT DISTINCT ON (t.id) t.id, t.title, lower(t.title) AS sort_key, t.catalogue,
                                   a.id AS artist_id, a.name AS artist, al.id AS album_id, al.title AS album,
                                   p.start_offset_seconds
                            FROM track_performances p
                                     JOIN track_tracks t ON t.id = p.track_id
                                     LEFT JOIN track_artists a ON a.id = t.artist_id
                                     LEFT JOIN track_albums al ON al.id = t.album_id
                            WHERE p.tune_id = :tune
                            ORDER BY t.id, p.position) one_per_track
                        """ + (afterId == null ? "" : "WHERE (sort_key, id) > (:sortKey, :id) ")
                        + "ORDER BY sort_key, id LIMIT :limit")
                .bind("tune", tuneId).bind("limit", limit);
        if (afterId != null) {
            spec = spec.bind("sortKey", afterSortKey).bind("id", afterId);
        }
        return spec.map(row -> new TuneTrackRow(new org.tunelad.track.TuneTrackDTO(row.get("id", String.class),
                        row.get("title", String.class), row.get("artist", String.class), row.get("artist_id", String.class),
                        row.get("album", String.class), row.get("album_id", String.class),
                        row.get("start_offset_seconds", BigDecimal.class).doubleValue(),
                        Boolean.TRUE.equals(row.get("catalogue", Boolean.class))), row.get("sort_key", String.class)))
                .all();
    }

    @Override
    public Mono<Map<String, Long>> countTracksByTune(java.util.Collection<String> tuneIds) {
        return counts("SELECT tune_id AS id, COUNT(DISTINCT track_id) AS n FROM track_performances WHERE tune_id IN (:ids) GROUP BY tune_id",
                tuneIds);
    }

    @Override
    public Mono<Map<String, Long>> countTracksBySet(java.util.Collection<String> setIds) {
        return counts("SELECT set_id AS id, COUNT(*) AS n FROM track_tracks WHERE set_id IN (:ids) GROUP BY set_id", setIds);
    }

    private Mono<Map<String, Long>> counts(String sql, java.util.Collection<String> ids) {
        if (ids.isEmpty()) {
            return Mono.just(Map.of());
        }
        return client.sql(sql).bind("ids", ids)
                .map(row -> Map.entry(row.get("id", String.class), row.get("n", Long.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    @Override
    public Mono<Track> save(Track track) {
        if (track.getId() == null || track.getId().isBlank()) {
            track.setId(UUID.randomUUID().toString());
        }
        var artist = track.getArtist();
        var set = track.getTuneSet();
        var setId = track.getSetId();
        var performances = track.getPerformances();
        var provenance = track.getProvenance();
        var catalogue = track.isCatalogue();
        var albumId = track.getAlbumId();
        var albumPosition = track.getAlbumPosition();
        var contentHash = track.getContentHash();
        var sessionRecording = track.isSessionRecording();
        var albumHint = track.getAlbumHint();
        var identificationFailed = track.isIdentificationFailed();
        track.setArtistId(artist == null ? null : artist.id());
        return trackRepository.save(track)
                .flatMap(saved -> storeSetId(saved.getId(), setId)
                        .then(storeAlbumPlace(saved.getId(), catalogue, albumId, albumPosition))
                        .then(storeContentHash(saved.getId(), contentHash))
                        .then(storeDeclared(saved.getId(), sessionRecording, albumHint))
                        .then(storeProvidedFields(saved.getId(), provenance))
                        .then(replacePerformances(saved.getId(), performances))
                        .then(createdAt(saved.getId())).doOnNext(saved::setCreatedAt).thenReturn(saved))
                .doOnNext(saved -> {
                    saved.setSetId(setId);
                    saved.setCatalogue(catalogue);
                    saved.setAlbumId(albumId);
                    saved.setAlbumPosition(albumPosition);
                    saved.setContentHash(contentHash);
                    saved.setSessionRecording(sessionRecording);
                    saved.setAlbumHint(albumHint);
                    // Not stored by a save: the track keeps the value it was loaded with
                    saved.setIdentificationFailed(identificationFailed);
                    saved.setArtist(artist);
                    saved.setTuneSet(set);
                    saved.setPerformances(performances);
                    saved.setProvenance(provenance);
                });
    }

    @Override
    public Flux<Track> findByAlbumId(String albumId) {
        return client.sql("SELECT id FROM track_tracks WHERE album_id = :album ORDER BY album_position NULLS LAST, created_at, id")
                .bind("album", albumId).map(row -> row.get("id", String.class)).all().collectList()
                .flatMapMany(ids -> hydrate(trackRepository.findAllById(ids)).collectMap(Track::getId)
                        .flatMapMany(byId -> Flux.fromIterable(ids).map(byId::get)));
    }

    @Override
    public Flux<Track> findCatalogueByArtistId(String artistId) {
        return client.sql("SELECT id FROM track_tracks WHERE catalogue AND artist_id = :artist ORDER BY album_id, album_position")
                .bind("artist", artistId).map(row -> row.get("id", String.class)).all().collectList()
                .flatMapMany(ids -> ids.isEmpty() ? Flux.<Track>empty()
                        : hydrate(trackRepository.findAllById(ids)).collectMap(Track::getId)
                        .flatMapMany(byId -> Flux.fromIterable(ids).map(byId::get)));
    }

    @Override
    public Mono<Track> findById(String id) {
        return hydrate(trackRepository.findById(id).flux()).next();
    }

    @Override
    public Mono<String> findIdByContentHash(String contentHash, String exceptId) {
        return client.sql("SELECT id FROM track_tracks WHERE content_hash = :hash AND id <> :except ORDER BY created_at, id LIMIT 1")
                .bind("hash", contentHash).bind("except", exceptId)
                .map(row -> row.get("id", String.class)).one();
    }

    @Override
    public Mono<Track> findByIdForUpdate(String id) {
        return client.sql("SELECT id FROM track_tracks WHERE id = :id FOR UPDATE").bind("id", id).fetch().first()
                .then(Mono.defer(() -> findById(id)));
    }

    @Override
    public Mono<Void> lock(java.util.Collection<String> ids) {
        return ids.isEmpty() ? Mono.empty()
                : client.sql("SELECT id FROM track_tracks WHERE id IN (:ids) ORDER BY id FOR UPDATE").bind("ids", ids).fetch().all().then();
    }

    /** Positions are unique per Album at every statement, so they go through a range nobody holds, then come back. */
    private static final int PARKING = 1_000_000;

    @Override
    public Mono<Void> place(String albumId, List<String> trackIds) {
        if (trackIds.isEmpty()) {
            return Mono.empty();
        }
        // The Tracks of the Album that are listed move out of the way of one another, then to their place
        return Flux.fromIterable(java.util.stream.IntStream.range(0, trackIds.size()).boxed().toList())
                .concatMap(i -> client.sql("""
                                UPDATE track_tracks SET album_id = :album, album_position = :position,
                                    album = CASE WHEN catalogue THEN album ELSE (SELECT title FROM track_albums WHERE id = :album) END
                                WHERE id = :id""")
                        .bind("album", albumId).bind("position", PARKING + i + 1).bind("id", trackIds.get(i)).then())
                .then(client.sql("UPDATE track_tracks SET album_position = album_position - :parking WHERE album_id = :album AND album_position > :parking")
                        .bind("parking", PARKING).bind("album", albumId).then());
    }

    @Override
    public Mono<Void> release(java.util.Collection<String> trackIds) {
        return trackIds.isEmpty() ? Mono.empty()
                : client.sql("UPDATE track_tracks SET album_id = NULL, album_position = NULL, album = NULL WHERE id IN (:ids)")
                .bind("ids", trackIds).then();
    }

    @Override
    public Mono<Void> renumber(String albumId) {
        return client.sql("""
                        UPDATE track_tracks t SET album_position = o.rn + :parking
                        FROM (SELECT id, row_number() OVER (ORDER BY album_position NULLS LAST, created_at, id) AS rn
                              FROM track_tracks WHERE album_id = :album) o WHERE t.id = o.id""")
                .bind("parking", PARKING).bind("album", albumId).then()
                .then(client.sql("UPDATE track_tracks SET album_position = album_position - :parking WHERE album_id = :album")
                        .bind("parking", PARKING).bind("album", albumId).then());
    }

    @Override
    public Mono<Void> renameAlbum(String albumId, String title) {
        return client.sql("UPDATE track_tracks SET album = :title WHERE album_id = :album AND NOT catalogue")
                .bind("title", title).bind("album", albumId).then();
    }

    @Override
    public Mono<Void> savePerformances(Track track) {
        return replacePerformances(track.getId(), track.getPerformances());
    }

    @Override
    public Mono<Boolean> markIdentificationFailed(String trackId, boolean failed) {
        return client.sql("UPDATE track_tracks SET identification_failed = :failed WHERE id = :id AND identification_failed <> :failed")
                .bind("failed", failed).bind("id", trackId).fetch().rowsUpdated().map(updated -> updated > 0);
    }

    @Override
    public Mono<Void> delete(Track track) {
        // its Performances go with it: ON DELETE CASCADE
        return trackRepository.delete(track);
    }

    /** Only a hash that is set is written: a Track loaded without its hash and saved again keeps the one it has. */
    private Mono<Void> storeContentHash(String trackId, String contentHash) {
        return contentHash == null ? Mono.empty()
                : client.sql("UPDATE track_tracks SET content_hash = :hash WHERE id = :track")
                .bind("track", trackId).bind("hash", contentHash).then();
    }

    private Mono<Void> storeDeclared(String trackId, boolean sessionRecording, String albumHint) {
        var spec = client.sql("UPDATE track_tracks SET session_recording = :session, album_hint = :hint WHERE id = :track")
                .bind("track", trackId).bind("session", sessionRecording);
        return (albumHint == null ? spec.bindNull("hint", String.class) : spec.bind("hint", albumHint)).then();
    }

    private Mono<Void> storeSetId(String trackId, String setId) {
        var spec = client.sql("UPDATE track_tracks SET set_id = :set WHERE id = :track").bind("track", trackId);
        return (setId == null ? spec.bindNull("set", String.class) : spec.bind("set", setId)).then();
    }

    private Mono<Void> storeAlbumPlace(String trackId, boolean catalogue, String albumId, Integer albumPosition) {
        var spec = client.sql("UPDATE track_tracks SET catalogue = :catalogue, album_id = :album, album_position = :position WHERE id = :track")
                .bind("track", trackId).bind("catalogue", catalogue);
        spec = albumId == null ? spec.bindNull("album", String.class) : spec.bind("album", albumId);
        spec = albumPosition == null ? spec.bindNull("position", Integer.class) : spec.bind("position", albumPosition);
        return spec.then();
    }

    private record Place(boolean catalogue, String albumId, Integer albumPosition, boolean sessionRecording, String albumHint,
                         java.time.Instant createdAt, boolean identificationFailed) {}

    private Mono<Map<String, Place>> placesOf(List<String> trackIds) {
        return client.sql("SELECT id, catalogue, album_id, album_position, session_recording, album_hint, created_at, identification_failed FROM track_tracks WHERE id IN (:ids)")
                .bind("ids", trackIds)
                .map(row -> Map.entry(row.get("id", String.class), new Place(Boolean.TRUE.equals(row.get("catalogue", Boolean.class)),
                        row.get("album_id", String.class), row.get("album_position", Integer.class),
                        Boolean.TRUE.equals(row.get("session_recording", Boolean.class)), row.get("album_hint", String.class), row.get("created_at", java.time.Instant.class),
                        Boolean.TRUE.equals(row.get("identification_failed", Boolean.class)))))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    private Mono<Void> storeProvidedFields(String trackId, Provenance provenance) {
        return client.sql("UPDATE track_tracks SET provided_text_fields = :fields WHERE id = :track")
                .bind("track", trackId).bind("fields", provenance.toColumn().toArray(new String[0])).then();
    }

    private Mono<Map<String, Provenance>> providedFieldsOf(List<String> trackIds) {
        return client.sql("SELECT id, provided_text_fields FROM track_tracks WHERE id IN (:ids)")
                .bind("ids", trackIds)
                .map(row -> Map.entry(row.get("id", String.class),
                        Provenance.fromColumn(List.of(row.get("provided_text_fields", String[].class)))))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    private Mono<Map<String, String>> setIdsOf(List<String> trackIds) {
        return client.sql("SELECT id, set_id FROM track_tracks WHERE id IN (:ids) AND set_id IS NOT NULL")
                .bind("ids", trackIds)
                .map(row -> Map.entry(row.get("id", String.class), row.get("set_id", String.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }

    private Mono<Void> replacePerformances(String trackId, List<Performance> performances) {
        return client.sql("DELETE FROM track_performances WHERE track_id = :track").bind("track", trackId).then()
                .thenMany(Flux.fromIterable(performances).concatMap(p -> {
                    var spec = client.sql("""
                                    INSERT INTO track_performances (track_id, position, tune_id, start_offset_seconds, key, notes, abc, identification, listed_name)
                                    VALUES (:track, :position, :tune, :offset, :key, :notes, :abc, :identification, :listed)""")
                            .bind("track", trackId).bind("position", p.position())
                            .bind("offset", BigDecimal.valueOf(p.startOffsetSeconds()))
                            .bind("identification", p.identification().column());
                    spec = p.tuneId() == null ? spec.bindNull("tune", String.class) : spec.bind("tune", p.tuneId());
                    spec = p.listedName() == null ? spec.bindNull("listed", String.class) : spec.bind("listed", p.listedName());
                    spec = p.key() == null ? spec.bindNull("key", String.class) : spec.bind("key", p.key());
                    spec = p.notes() == null ? spec.bindNull("notes", String.class) : spec.bind("notes", p.notes());
                    spec = p.abc() == null ? spec.bindNull("abc", String.class) : spec.bind("abc", p.abc());
                    return spec.then();
                }))
                .then();
    }

    /** Loads the Artists, Sets and Performances of all the tracks with one query each, rather than one per track. */
    private Flux<Track> hydrate(Flux<Track> found) {
        return found.collectList().flatMapMany(list -> {
            if (list.isEmpty()) {
                return Flux.empty();
            }
            var artistIds = list.stream().map(Track::getArtistId).filter(Objects::nonNull).distinct().toList();
            var trackIds = list.stream().map(Track::getId).toList();
            return setIdsOf(trackIds).flatMap(setIdByTrack -> Mono.zip(
                            artists.findAllById(artistIds).collectMap(Artist::id, Function.identity()),
                            sets.findAllById(setIdByTrack.values().stream().distinct().toList())
                                    .collectMap(SetDTO::id, Function.identity()),
                            performancesOf(trackIds), providedFieldsOf(trackIds), placesOf(trackIds),
                            durations.durationsOf(trackIds))
                    .map(loaded -> {
                        list.forEach(track -> {
                            track.setArtist(track.getArtistId() == null ? null : loaded.getT1().get(track.getArtistId()));
                            track.setSetId(setIdByTrack.get(track.getId()));
                            track.setTuneSet(track.getSetId() == null ? null : loaded.getT2().get(track.getSetId()));
                            track.setPerformances(loaded.getT3().getOrDefault(track.getId(), new ArrayList<>()));
                            var place = loaded.getT5().get(track.getId());
                            track.setCatalogue(place.catalogue());
                            track.setAlbumId(place.albumId());
                            track.setAlbumPosition(place.albumPosition());
                            track.setSessionRecording(place.sessionRecording());
                            track.setAlbumHint(place.albumHint());
                            track.setCreatedAt(place.createdAt());
                            track.setIdentificationFailed(place.identificationFailed());
                            // Only audio has a duration: a Catalogue Track has none
                            track.setDurationSeconds(place.catalogue() ? null : loaded.getT6().get(track.getId()));
                            track.setProvenance(loaded.getT4().getOrDefault(track.getId(), Provenance.none()));
                        });
                        return list;
                    })).flatMapMany(Flux::fromIterable);
        });
    }

    private Mono<Map<String, List<Performance>>> performancesOf(List<String> trackIds) {
        if (trackIds.isEmpty()) {
            return Mono.just(Map.of());
        }
        return client.sql("""
                        SELECT track_id, position, tune_id, start_offset_seconds, key, notes, abc, identification, listed_name
                        FROM track_performances WHERE track_id IN (:ids) ORDER BY track_id, position""")
                .bind("ids", trackIds)
                .map(row -> Map.entry(row.get("track_id", String.class), new Performance(
                        row.get("position", Integer.class), row.get("tune_id", String.class),
                        row.get("start_offset_seconds", BigDecimal.class).doubleValue(),
                        row.get("key", String.class), row.get("notes", String.class), row.get("abc", String.class),
                        org.tunelad.track.IdentificationState.fromColumn(row.get("identification", String.class)),
                        row.get("listed_name", String.class))))
                .all()
                .collect(HashMap::new, (map, entry) ->
                        map.computeIfAbsent(entry.getKey(), k -> new ArrayList<>()).add(entry.getValue()));
    }
}
