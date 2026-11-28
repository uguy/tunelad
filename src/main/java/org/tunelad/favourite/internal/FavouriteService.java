package org.tunelad.favourite.internal;

import org.springframework.stereotype.Service;
import org.tunelad.account.AccountRef;
import org.tunelad.favourite.event.FavouriteChanged;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackPage;
import org.tunelad.track.TrackService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Marks, unmarks and lists an account's favourite tracks. */
@Service
public class FavouriteService {

    private final Favourites favourites;
    private final TrackService tracks;
    private final TransactionalEvents events;

    FavouriteService(Favourites favourites, TrackService tracks, TransactionalEvents events) {
        this.favourites = favourites;
        this.tracks = tracks;
        this.events = events;
    }

    /**
     * Marks the track as a favourite of the account; marking it again changes nothing. Fails with
     * {@link NotFoundException} when no track has that id. Announces the change, once it is committed, only when
     * there was one.
     */
    @ReactiveTransactional
    public Mono<Void> mark(AccountRef account, String trackId) {
        return tracks.findById(trackId)
                .switchIfEmpty(Mono.error(() -> new NotFoundException("No track found for id: " + trackId)))
                .then(favourites.add(account.id(), trackId))
                .filter(Boolean::booleanValue)
                .flatMap(added -> events.publish(new FavouriteChanged(account.id(), trackId)));
    }

    /** Removes the track from the account's favourites; unmarking a track that is not one changes nothing. */
    @ReactiveTransactional
    public Mono<Void> unmark(AccountRef account, String trackId) {
        return favourites.remove(account.id(), trackId)
                .filter(Boolean::booleanValue)
                .flatMap(removed -> events.publish(new FavouriteChanged(account.id(), trackId)));
    }

    /**
     * A page of at most {@code limit} of the account's favourite tracks, most recently marked first, after the cursor
     * {@code after} (the first page when null or blank); tracks that no longer exist are left out, so a page may hold
     * fewer than {@code limit} and still have a next cursor. Fails with {@code BadRequestException} when
     * {@code after} is not a cursor issued here.
     */
    @ReactiveTransactional(readOnly = true)
    public Mono<TrackPage> list(AccountRef account, String after, int limit) {
        return Mono.fromSupplier(() -> after == null || after.isBlank() ? Optional.<FavouriteCursor>empty()
                        : Optional.of(FavouriteCursor.decode(after)))
                .flatMap(cursor -> favourites.page(account.id(), cursor.orElse(null), limit + 1).collectList())
                .flatMap(found -> {
                    var page = found.subList(0, Math.min(limit, found.size()));
                    var next = found.size() > limit
                            ? new FavouriteCursor(page.get(page.size() - 1).createdAt(), page.get(page.size() - 1).trackId()).encode()
                            : null;
                    var ids = page.stream().map(Favourites.Marked::trackId).toList();
                    return tracks.findAllById(ids)
                            .collect(Collectors.toMap(TrackDTO::id, Function.identity()))
                            .map(byId -> new TrackPage(ids.stream().map(byId::get).filter(Objects::nonNull).toList(), next));
                });
    }

    /** The ids of every track the account marked, most recently marked first. */
    @ReactiveTransactional(readOnly = true)
    public Flux<String> ids(AccountRef account) {
        return favourites.trackIdsOf(account.id());
    }
}
