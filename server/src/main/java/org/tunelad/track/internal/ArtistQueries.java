package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.ArtistPage;
import org.tunelad.track.TrackPage;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.tunelad.track.internal.ArtistRules.blankToNull;

/** The read side of Artists: one Artist, pages of them, and their Albums, Tracks and top Tunes. */
@Service
@RequiredArgsConstructor
public class ArtistQueries {

    private final Artists artists;

    private final Albums albums;

    private final Tracks tracks;

    private final TrackMapper trackMapper;

    private final AlbumMapper albumMapper;

    private final TuneCatalog tunes;

    private final ArtistViews views;

    private static final int TOP_TUNES = 10;

    /** The Artist with its counts and the Tunes it plays most. */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> find(String id) {
        return views.existing(id).flatMap(views::toDto)
                .flatMap(artist -> topTunes(id).map(artist::withTopTunes));
    }

    /**
     * A page of at most {@code limit} Artists matching the filters, sorted, after the cursor {@code after} (the first
     * page when null or blank). Every filter is optional: {@code kind} is {@code musician}, {@code band} or {@code none};
     * {@code sort} is {@code tracks} (the default), {@code albums}, {@code tunes} or {@code name}. Fails with 400 for
     * another kind or sort, or a cursor not issued here for this sort.
     */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistPage> findPage(String name, String kind, String instrument, boolean needsInfo, String sort, String after, int limit) {
        return Mono.fromSupplier(() -> {
                    var order = sort(sort);
                    var unclassified = kind != null && kind.strip().equalsIgnoreCase("none");
                    var query = new ArtistQuery(blankToNull(name), unclassified || blankToNull(kind) == null ? null : kind(kind), unclassified,
                            blankToNull(instrument), needsInfo, order);
                    return Map.entry(query, after == null || after.isBlank() ? Optional.<ArtistCursor>empty()
                            : Optional.of(ArtistCursor.decode(after, order)));
                })
                .flatMap(asked -> artists.findPage(asked.getKey(), asked.getValue().map(ArtistCursor::count).orElse(0L),
                        asked.getValue().map(ArtistCursor::nameKey).orElse(null), asked.getValue().map(ArtistCursor::id).orElse(null),
                        limit + 1).collectList()
                        .map(found -> {
                            var page = found.subList(0, Math.min(limit, found.size()));
                            var last = page.isEmpty() ? null : page.get(page.size() - 1);
                            var next = found.size() > limit ? new ArtistCursor(asked.getKey().sort(), count(last, asked.getKey().sort()),
                                    last.artist().name().toLowerCase(Locale.ROOT), last.artist().id()).encode() : null;
                            return new ArtistPage(page.stream().map(this::toListed).toList(), next);
                        }));
    }

    /** The Albums of the Artist, newest first; fails with 404 when there is no such Artist. */
    @ReactiveTransactional(readOnly = true)
    public Flux<AlbumDTO> albums(String id) {
        return views.existing(id).thenMany(albums.findAllByArtist(id)).map(album -> albumMapper.toDto(album, List.of()));
    }

    /** A page of the Artist's Tracks, most recent first, with their Performances; fails with 404 when there is no such Artist. */
    @ReactiveTransactional(readOnly = true)
    public Mono<TrackPage> tracks(String id, String after, int limit) {
        return views.existing(id)
                .then(Mono.fromSupplier(() -> after == null || after.isBlank() ? Optional.<TrackCursor>empty()
                        : Optional.of(TrackCursor.decode(after))))
                .flatMap(cursor -> tracks.findPageByArtist(id, cursor.map(TrackCursor::createdAt).orElse(null),
                        cursor.map(TrackCursor::id).orElse(null), limit + 1).collectList())
                .map(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var last = page.isEmpty() ? null : page.get(page.size() - 1);
                    var next = found.size() > limit ? new TrackCursor(last.createdAt(), last.track().getId()).encode() : null;
                    return new TrackPage(page.stream().map(positioned -> trackMapper.toDto(positioned.track())).toList(), next);
                });
    }

    private Mono<List<ArtistDTO.TopTune>> topTunes(String id) {
        return artists.topTunes(id, TOP_TUNES).collectList().flatMap(counts -> counts.isEmpty() ? Mono.just(List.<ArtistDTO.TopTune>of())
                : tunes.findAllById(counts.stream().map(Artists.TuneCount::tuneId).toList()).collectMap(TuneDTO::id, Function.identity())
                .map(byId -> counts.stream().filter(count -> byId.containsKey(count.tuneId()))
                        .map(count -> new ArtistDTO.TopTune(count.tuneId(), byId.get(count.tuneId()).name(),
                                byId.get(count.tuneId()).danceType(), count.tracks())).toList()));
    }

    private ArtistDTO toListed(ArtistRow row) {
        var artist = row.artist();
        return new ArtistDTO(artist.id(), artist.name(), artist.kind(), AlbumMapper.provenance(artist.kind(), artist.kindSource()),
                List.of(), List.of(), artist.origin(), artist.activeSince(), row.instruments(), artist.bio(), artist.bioUrl(), artist.website(),
                artist.hasPhoto() ? "/api/artists/" + artist.id() + "/photo" : null, artist.detailSources(),
                row.counts().tracks(), row.counts().albums(), row.counts().tunes(), row.completeness(), List.of());
    }

    private static long count(ArtistRow row, ArtistQuery.Sort sort) {
        return switch (sort) {
            case TRACKS -> row.counts().tracks();
            case ALBUMS -> row.counts().albums();
            case TUNES -> row.counts().tunes();
            case NAME -> 0;
        };
    }

    private static ArtistQuery.Sort sort(String sort) {
        if (blankToNull(sort) == null) {
            return ArtistQuery.Sort.TRACKS;
        }
        return java.util.Arrays.stream(ArtistQuery.Sort.values()).filter(order -> order.column().equalsIgnoreCase(sort.strip())).findFirst()
                .orElseThrow(() -> new BadRequestException("sort must be tracks, albums, tunes or name"));
    }

    private static ArtistKind kind(String kind) {
        try {
            return ArtistKind.fromColumn(kind.strip().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("kind must be musician, band or none");
        }
    }

    /** The Artist of this name, with its members; empty when there is none. */
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findByName(String name) {
        return artists.findByName(name).flatMap(views::toDto);
    }

    /** The Bands an Account declared whose name matches this one ignoring case, whitespace, punctuation and a leading "The". */
    @ReactiveTransactional(readOnly = true)
    public Flux<ArtistDTO> findDeclaredBands(String name) {
        return artists.findDeclaredBands(name).concatMap(views::toDto);
    }
}
