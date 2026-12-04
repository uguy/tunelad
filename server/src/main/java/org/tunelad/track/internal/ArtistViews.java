package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.event.ArtistChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.tunelad.track.internal.ArtistRules.blankToNull;

/**
 * What every Artist service needs to show and announce an Artist: the complete representation, the announcement of
 * a change, the lookup that fails with 404 and the creation on first use. They share it so that none depends on another.
 */
@Service
@RequiredArgsConstructor
public class ArtistViews {

    private final Artists artists;

    private final TransactionalEvents events;

    Mono<Artist> existing(String id) {
        return artists.find(id).switchIfEmpty(Mono.error(() -> new NotFoundException("No artist " + id)));
    }

    Mono<ArtistDTO> toDto(Artist artist) {
        // Re-read the Artist: its kind may have changed with the members, and its details with the call
        return artists.find(artist.id()).flatMap(current -> {
            var members = current.kind() == ArtistKind.BAND ? refs(artists.memberships(current.id())) : Mono.just(List.<ArtistDTO.Ref>of());
            var bands = current.kind() == ArtistKind.MUSICIAN ? refs(artists.bandMemberships(current.id())) : Mono.just(List.<ArtistDTO.Ref>of());
            return Mono.zip(members, bands, artists.instruments(current.id()).collectList(), artists.counts(current.id()))
                    .map(all -> new ArtistDTO(current.id(), current.name(), current.kind(), AlbumMapper.provenance(current.kind(), current.kindSource()),
                            all.getT1(), all.getT2(), current.origin(), current.activeSince(), all.getT3(), current.bio(), current.bioUrl(), current.website(),
                            current.hasPhoto() ? "/api/artists/" + current.id() + "/photo" : null, current.detailSources(),
                            all.getT4().tracks(), all.getT4().albums(), all.getT4().tunes(), completeness(current, all.getT3()), List.of()));
        });
    }

    Mono<ArtistDTO> announce(ArtistDTO artist, Origin origin) {
        return events.publish(new ArtistChanged(artist, origin)).thenReturn(artist);
    }

    /**
     * The Artist of this name, created when there is none, as {@link Artists#findOrCreate} does; when this call created
     * it, {@link ArtistChanged} announces it with the origin, so that it can be enriched. Empty for a blank name. Needs
     * a transaction, whose commit lets the listeners see the Artist.
     */
    public Mono<Artist> findOrCreate(String name, Origin origin) {
        return artists.findOrCreateReported(name)
                .flatMap(found -> found.created()
                        ? toDto(found.artist()).flatMap(dto -> announce(dto, origin)).thenReturn(found.artist())
                        : Mono.just(found.artist()));
    }

    private static Mono<List<ArtistDTO.Ref>> refs(Flux<Membership> memberships) {
        return memberships.map(membership -> new ArtistDTO.Ref(membership.artist().id(), membership.artist().name(), membership.from(), membership.until()))
                .collectList();
    }

    /** The share, from 0 to 1, of kind, instruments, origin, active since and bio that are set. */
    private static double completeness(Artist artist, List<String> instruments) {
        var set = (artist.kind() != null ? 1 : 0) + (instruments.isEmpty() ? 0 : 1) + (blankToNull(artist.origin()) != null ? 1 : 0)
                + (artist.activeSince() != null ? 1 : 0) + (blankToNull(artist.bio()) != null ? 1 : 0);
        return set / 5.0;
    }
}
