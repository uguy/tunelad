package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.ForbiddenException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.event.TrackUpdated;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.function.Function;

/** Changes that apply to several Tracks at once, all or nothing. */
@Service
@RequiredArgsConstructor
public class TrackBatchService {

    private final Tracks tracks;

    private final ArtistService artistService;

    private final TrackMapper trackMapper;

    private final TransactionalEvents events;

    /**
     * Gives the Tracks this Artist, found by name ignoring case and whitespace or created. Fails with 400 for a blank
     * name or a blank id, 404 for an unknown Track and 403, changing nothing, when the account may not change one of
     * them. A name given here is an Account's: tags read from the audio never replace it. An id named twice counts once.
     */
    @ReactiveTransactional
    public Mono<Void> setArtist(List<String> trackIds, String artistName, AccountRef account) {
        if (artistName == null || artistName.isBlank()) {
            return Mono.error(new BadRequestException("An artist needs a name."));
        }
        if (trackIds == null || trackIds.stream().anyMatch(id -> id == null || id.isBlank())) {
            return Mono.error(new BadRequestException("trackIds needs track ids."));
        }
        var ids = trackIds.stream().map(String::strip).distinct().toList();
        return tracks.lock(ids).then(tracks.findAllById(ids).collectMap(Track::getId, Function.identity())).flatMap(found -> {
            var missing = ids.stream().filter(id -> !found.containsKey(id)).findFirst();
            if (missing.isPresent()) {
                return Mono.<Void>error(new NotFoundException("No track found for id: " + missing.get()));
            }
            var refused = found.values().stream().filter(track -> !track.isArrangeableBy(account)).findFirst();
            if (refused.isPresent()) {
                return Mono.<Void>error(new ForbiddenException("Account " + account.id() + " may not change track "
                        + refused.get().getId() + " (" + refused.get().getTitle() + ")"));
            }
            return artistService.findOrCreate(artistName, Origin.ACCOUNT).flatMap(artist -> Flux.fromIterable(ids).concatMap(id -> {
                var track = found.get(id);
                track.setArtist(artist);
                if (!track.getProvidedTextFields().contains("artist")) {
                    var provided = new java.util.ArrayList<>(track.getProvidedTextFields());
                    provided.add("artist");
                    track.setProvidedTextFields(provided);
                }
                return tracks.save(track).flatMap(saved -> events.publish(new TrackUpdated(trackMapper.toDto(saved))));
            }).then());
        });
    }
}
