package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.ForbiddenException;
import org.tunelad.media.CoverStore;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.AlbumPage;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.AlbumDeleted;
import org.tunelad.track.event.TrackDeleted;
import org.tunelad.track.event.TrackUpdated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Albums by hand: created by any authenticated Account, read by anyone. */
@Service
@RequiredArgsConstructor
public class AlbumService {

    private final Albums albums;

    private final Tracks tracks;

    private final DefaultArtistService artistService;

    private final TrackMapper trackMapper;

    private final AlbumMapper albumMapper;

    private final TransactionalEvents events;

    private final CoverStore covers;

    private static final int MAX_DESCRIPTION = 10_000;

    /** Fails with 400 for a blank title or Artist name. The Artist is found by name, or created unclassified. */
    @ReactiveTransactional
    public Mono<AlbumDTO> create(String title, String artistName, String coverUrl, LocalDate releaseDate) {
        if (title == null || title.isBlank()) {
            return Mono.error(new BadRequestException("An album needs a title."));
        }
        return artistService.findOrCreate(artistName, Origin.ACCOUNT)
                .switchIfEmpty(Mono.error(() -> new BadRequestException("An album needs an artist.")))
                .flatMap(artist -> {
                    var album = new Album();
                    album.setTitle(title.strip());
                    album.setArtist(artist);
                    album.setCoverUrl(blankToNull(coverUrl));
                    album.setReleaseDate(releaseDate);
                    return albums.save(album);
                })
                .map(album -> albumMapper.toDto(album, List.of()))
                .flatMap(dto -> events.publish(new AlbumChanged(dto, Origin.ACCOUNT)).thenReturn(dto));
    }

    /**
     * A page of at most {@code limit} Albums by (title, id), without their Tracks, after the cursor {@code after} (the
     * first page when null or blank). Fails with {@link BadRequestException} when {@code after} is not a cursor issued here.
     */
    @ReactiveTransactional(readOnly = true)
    public Mono<AlbumPage> findPage(String after, int limit) {
        return Mono.fromSupplier(() -> after == null || after.isBlank() ? Optional.<AlbumCursor>empty()
                        : Optional.of(AlbumCursor.decode(after)))
                .flatMap(cursor -> albums.findPage(cursor.map(AlbumCursor::title).orElse(null),
                        cursor.map(AlbumCursor::id).orElse(null), limit + 1).collectList())
                .map(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var last = page.isEmpty() ? null : page.get(page.size() - 1);
                    var next = found.size() > limit ? new AlbumCursor(last.getTitle(), last.getId()).encode() : null;
                    return new AlbumPage(page.stream().map(album -> albumMapper.toDto(album, List.of())).toList(), next);
                });
    }

    /** The Albums the Tune appears on, by title, without their Tracks; empty when there are none. */
    @ReactiveTransactional(readOnly = true)
    public Flux<AlbumDTO> findByTune(String tuneId) {
        return albums.findAllByTune(tuneId).map(album -> albumMapper.toDto(album, List.of()));
    }

    /** The Album with its Tracks in order; fails with 404 when there is none. */
    @ReactiveTransactional(readOnly = true)
    public Mono<AlbumDTO> find(String id) {
        return albums.findById(id)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No album found for id: " + id)))
                .flatMap(album -> tracks.findByAlbumId(id).map(trackMapper::toDto).collectList()
                        .map(list -> albumMapper.toDto(album, list)));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /**
     * Replaces the title, Artist, release date and description of the Album, all declared; an absent date or description
     * is cleared. The Artist is found by name or created. Fails with 404 for an unknown Album, 400 for a blank title or
     * Artist (or too long a description) and 409 when another Album of that Artist has the title. The Tracks of the Album
     * take its new title and are announced, as is the Album.
     */
    @ReactiveTransactional
    public Mono<AlbumDTO> update(String id, String title, String artistName, LocalDate releaseDate, String description) {
        if (title == null || title.isBlank()) {
            return Mono.error(new BadRequestException("An album needs a title."));
        }
        if (description != null && description.length() > MAX_DESCRIPTION) {
            return Mono.error(new BadRequestException("The description is longer than " + MAX_DESCRIPTION + " characters."));
        }
        var cleaned = title.strip();
        return existing(id).flatMap(album -> artistService.findOrCreate(artistName, Origin.ACCOUNT)
                .switchIfEmpty(Mono.error(() -> new BadRequestException("An album needs an artist.")))
                .flatMap(artist -> albums.findByArtistAndTitle(artist.id(), cleaned)
                        .filter(other -> !other.getId().equals(id)).hasElement()
                        .flatMap(taken -> taken ? Mono.<Void>error(taken(artist.name(), cleaned))
                                : albums.update(id, cleaned, artist.id(), releaseDate, blankToNull(description))
                                .onErrorMap(org.springframework.dao.DuplicateKeyException.class, error -> taken(artist.name(), cleaned))))
                .then(Mono.defer(() -> cleaned.equals(album.getTitle()) ? Mono.just(List.<String>of())
                        : tracks.renameAlbum(id, cleaned).then(tracks.findByAlbumId(id).filter(track -> !track.isCatalogue())
                        .map(Track::getId).collectList())))
                .flatMap(renamed -> announce(List.of(id), renamed, List.of()))
                .then(Mono.defer(() -> find(id))));
    }

    /**
     * Appends the Tracks to the Album in the given order, taking each off the Album it was on (which closes the gap).
     * A Track already on this Album stays where it is. Fails with 404 for an unknown Album or Track, 400 for an id
     * named twice, and 403, changing nothing, when the account may not change a Track that moves.
     */
    @ReactiveTransactional
    public Mono<Void> addTracks(String albumId, List<String> trackIds, AccountRef account) {
        return distinct(trackIds, false).flatMap(ids -> existing(albumId)
                .then(load(ids, true))
                .flatMap(requested -> tracks.findByAlbumId(albumId).collectList().flatMap(current -> {
                    var onAlbum = ids(current);
                    var joining = ids.stream().filter(id -> !onAlbum.contains(id)).map(requested::get).toList();
                    var refused = joining.stream().filter(track -> !track.isArrangeableBy(account)).findFirst();
                    if (refused.isPresent()) {
                        return Mono.<Void>error(refused(refused.get(), account));
                    }
                    var order = new ArrayList<>(onAlbum);
                    joining.forEach(track -> order.add(track.getId()));
                    return arrange(albumId, order, joining, List.of());
                })));
    }

    /**
     * Sets the Tracks of the Album, in this order: those left out and with audio leave it, Catalogue Tracks left out are
     * deleted, those added join it. Reordering alone is open to any account; adding or removing a Track needs the
     * right to change it, else the whole request is 403. Fails with 404 for an unknown Album, 400 for an id named twice
     * or that is no Track.
     */
    @ReactiveTransactional
    public Mono<Void> setTracks(String albumId, List<String> trackIds, AccountRef account) {
        return distinct(trackIds, true).flatMap(ids -> existing(albumId)
                .then(load(ids, false))
                .flatMap(requested -> tracks.findByAlbumId(albumId).collectList().flatMap(current -> {
                    var wanted = new HashSet<>(ids);
                    var onAlbum = ids(current);
                    var leaving = current.stream().filter(track -> !wanted.contains(track.getId())).toList();
                    var joining = ids.stream().filter(id -> !onAlbum.contains(id)).map(requested::get).toList();
                    var refused = java.util.stream.Stream.concat(leaving.stream(), joining.stream())
                            .filter(track -> !track.isArrangeableBy(account)).findFirst();
                    if (refused.isPresent()) {
                        return Mono.<Void>error(refused(refused.get(), account));
                    }
                    return arrange(albumId, ids, joining, leaving);
                })));
    }

    /**
     * Deletes the Album: its Tracks with audio stay with no Album, its Catalogue Tracks are deleted, its stored cover
     * goes. Fails with 404 for an unknown Album.
     */
    @ReactiveTransactional
    public Mono<Void> delete(String albumId) {
        return existing(albumId).flatMap(album -> tracks.findByAlbumId(albumId).collectList().flatMap(current -> {
            var withAudio = current.stream().filter(track -> !track.isCatalogue()).map(Track::getId).toList();
            var catalogue = current.stream().filter(Track::isCatalogue).toList();
            return tracks.release(withAudio)
                    .then(Flux.fromIterable(catalogue).concatMap(tracks::delete).then())
                    .then(covers.delete(albumId))
                    .then(albums.delete(albumId))
                    .then(Flux.fromIterable(withAudio).concatMap(this::announceTrack).then())
                    .then(Flux.fromIterable(catalogue).concatMap(track -> events.publish(new TrackDeleted(track.getId()))).then())
                    .then(events.publish(new AlbumDeleted(albumId)));
        }));
    }

    /** Stores the image as the Album's cover, declared; the caller has checked its type and size. */
    @ReactiveTransactional
    public Mono<Void> setCover(String albumId, byte[] image, String contentType) {
        return existing(albumId)
                .then(covers.store(albumId, image, contentType))
                .then(albums.setCover(albumId, "/api/albums/" + albumId + "/cover"))
                .then(Mono.defer(() -> announce(List.of(albumId), List.of(), List.of())));
    }

    /** Removes the Album's cover and its stored image; nothing to do when there is none. */
    @ReactiveTransactional
    public Mono<Void> removeCover(String albumId) {
        return existing(albumId)
                .then(covers.delete(albumId))
                .then(albums.clearCover(albumId))
                .then(Mono.defer(() -> announce(List.of(albumId), List.of(), List.of())));
    }

    /**
     * Puts the Tracks on the Album in this order, closes the gap each Album that lost one is left with, and deletes or
     * releases those that leave; then announces the Albums once each and the Tracks that changed.
     */
    private Mono<Void> arrange(String albumId, List<String> order, List<Track> joining, List<Track> leaving) {
        var vacated = joining.stream().map(Track::getAlbumId).filter(id -> id != null && !id.equals(albumId))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        var released = leaving.stream().filter(track -> !track.isCatalogue()).map(Track::getId).toList();
        var deleted = leaving.stream().filter(Track::isCatalogue).toList();
        return tracks.release(released)
                .then(Flux.fromIterable(deleted).concatMap(tracks::delete).then())
                .then(tracks.place(albumId, order))
                .then(Flux.fromIterable(vacated).concatMap(tracks::renumber).then())
                .then(Mono.defer(() -> {
                    var affected = new ArrayList<String>();
                    affected.add(albumId);
                    affected.addAll(vacated);
                    var changed = new ArrayList<>(joining.stream().map(Track::getId).toList());
                    changed.addAll(released);
                    return announce(affected, changed, deleted.stream().map(Track::getId).toList());
                }));
    }

    /** One {@link AlbumChanged} per Album, a {@link TrackUpdated} per Track that changed and a {@link TrackDeleted} per Track deleted. */
    private Mono<Void> announce(List<String> albumIds, List<String> changedTracks, List<String> deletedTracks) {
        return Flux.fromIterable(albumIds).concatMap(id -> albums.findById(id)
                        .flatMap(album -> events.publish(new AlbumChanged(albumMapper.toDto(album, List.of()), Origin.ACCOUNT))))
                .thenMany(Flux.fromIterable(changedTracks).concatMap(this::announceTrack))
                .thenMany(Flux.fromIterable(deletedTracks).concatMap(id -> events.publish(new TrackDeleted(id))))
                .then();
    }

    private Mono<Void> announceTrack(String trackId) {
        return tracks.findById(trackId).flatMap(track -> events.publish(new TrackUpdated(trackMapper.toDto(track))));
    }

    private Mono<Album> existing(String id) {
        return albums.findById(id).switchIfEmpty(Mono.error(() -> new NotFoundException("No album found for id: " + id)));
    }

    /** The ids without surrounding blanks; 400 for a blank one or one named twice. An empty list is fine when {@code allowEmpty}, or does nothing. */
    private static Mono<List<String>> distinct(List<String> trackIds, boolean allowEmpty) {
        if (trackIds == null) {
            return Mono.error(new BadRequestException("trackIds is needed."));
        }
        if (trackIds.stream().anyMatch(id -> id == null || id.isBlank())) {
            return Mono.error(new BadRequestException("A track id is blank."));
        }
        var ids = trackIds.stream().map(String::strip).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            return Mono.error(new BadRequestException("A track is named twice."));
        }
        return ids.isEmpty() && !allowEmpty ? Mono.empty() : Mono.just(ids);
    }

    /**
     * Locks and loads the Tracks by id. An id that is no Track is 404 when {@code notFound}, else 400 (it names a Track
     * that exists nowhere).
     */
    private Mono<Map<String, Track>> load(List<String> ids, boolean notFound) {
        return tracks.lock(ids).then(tracks.findAllById(ids).collectMap(Track::getId, Function.identity()))
                .flatMap(found -> {
                    var missing = ids.stream().filter(id -> !found.containsKey(id)).findFirst();
                    return missing.isEmpty() ? Mono.just(found)
                            : Mono.<Map<String, Track>>error(notFound ? new NotFoundException("No track found for id: " + missing.get())
                            : new BadRequestException("No track found for id: " + missing.get()));
                });
    }

    private static List<String> ids(List<Track> tracks) {
        return tracks.stream().map(Track::getId).toList();
    }

    private static ForbiddenException refused(Track track, AccountRef account) {
        return new ForbiddenException("Account " + account.id() + " may not change track " + track.getId() + " (" + track.getTitle() + ")");
    }

    private static ResponseStatusException taken(String artist, String title) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The artist " + artist + " has an album titled " + title + " already.");
    }
}
