package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.AlbumPage;
import org.tunelad.track.event.AlbumChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Albums by hand: created by any authenticated Account, read by anyone. */
@Service
@RequiredArgsConstructor
public class AlbumService {

    private final Albums albums;

    private final Tracks tracks;

    private final Artists artists;

    private final TrackMapper trackMapper;

    private final AlbumMapper albumMapper;

    private final TransactionalEvents events;

    /** Fails with 400 for a blank title or Artist name. The Artist is found by name, or created unclassified. */
    @ReactiveTransactional
    public Mono<AlbumDTO> create(String title, String artistName, String coverUrl, LocalDate releaseDate) {
        if (title == null || title.isBlank()) {
            return Mono.error(new BadRequestException("An album needs a title."));
        }
        return artists.findOrCreate(artistName)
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
                .flatMap(dto -> events.publish(new AlbumChanged(dto)).thenReturn(dto));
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
}
