package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.media.CoverStore;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.command.FillArtistPhoto;
import reactor.core.publisher.Mono;

import java.util.Optional;

/** The photo of an Artist, declared by an Account or found by a source. */
@Service
@RequiredArgsConstructor
public class ArtistPhotos {

    private final Artists artists;

    private final CoverStore covers;

    private final ArtistViews views;

    /** Stores the image as the Artist's photo, declared. The caller has checked its type and size. */
    @ReactiveTransactional
    public Mono<Void> setPhoto(String id, byte[] image, String contentType) {
        return views.existing(id)
                .flatMap(artist -> covers.store(photoKey(id), image, contentType)
                        .then(artists.markPhoto(id, null))
                        .then(Mono.defer(() -> views.toDto(artist)))
                        .flatMap(dto -> views.announce(dto, Origin.ACCOUNT)))
                .then();
    }

    /** Deletes the Artist's photo, with its stored image; nothing to do when there is none. */
    @ReactiveTransactional
    public Mono<Void> removePhoto(String id) {
        return views.existing(id)
                .flatMap(artist -> covers.delete(photoKey(id))
                        .then(artists.clearPhoto(id))
                        .then(Mono.defer(() -> views.toDto(artist)))
                        .flatMap(dto -> views.announce(dto, Origin.ACCOUNT)))
                .then();
    }

    /** The key of the Artist's photo in the cover store; no Album id contains a slash. */
    static String photoKey(String id) {
        return "artist/" + id;
    }

    /**
     * Stores a photo found by a source, after the checks of an upload; empty when the image is rejected, the Artist is
     * unknown, or its photo is declared or found by a source that is not outranked.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> fillPhoto(FillArtistPhoto command) {
        if (command.source() == null || command.source().isBlank()) {
            return Mono.error(new BadRequestException("A found value needs its source."));
        }
        var image = command.image();
        var type = image == null || image.length > ImageType.MAX_BYTES ? Optional.<String>empty() : ImageType.of(image);
        if (type.isEmpty()) {
            return Mono.empty();
        }
        return artists.findByName(command.name())
                .filterWhen(artist -> artists.photoReplaceable(artist.id(), command.outranks()))
                .flatMap(artist -> covers.store(photoKey(artist.id()), image, type.get())
                        .then(artists.markPhoto(artist.id(), command.source()))
                        .then(Mono.defer(() -> views.toDto(artist)))
                        .flatMap(dto -> views.announce(dto, Origin.ENRICHMENT)));
    }
}
