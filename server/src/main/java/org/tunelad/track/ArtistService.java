package org.tunelad.track;

import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillArtistPhoto;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** The Artist use cases other modules call: what sources found about an Artist, and how to look one up. */
public interface ArtistService {

    /**
     * Stores what a source found about an Artist: creates it when absent (by name, ignoring case and surrounding
     * whitespace), sets its kind and its Band members (as Musicians) only where they are empty or were found by a
     * lower-priority source, recording the source as their Provenance. A declared kind or member is never changed.
     * Fails with {@code BadRequestException} for a blank name or source.
     */
    Mono<ArtistDTO> execute(ClassifyArtist command);

    /**
     * Stores a photo a source found for the Artist of the command's name, when the image passes the checks of an upload
     * and the Artist has no photo or one found by a lower-priority source. Emits the Artist, and completes empty when
     * nothing was stored (no such Artist, a rejected image, or a photo that stays). Announces {@code ArtistChanged}.
     */
    Mono<ArtistDTO> execute(FillArtistPhoto command);

    /** The Artist with this id, with its members; empty when there is none. */
    Mono<ArtistDTO> findArtistById(String id);

    /** The Artist of this name, ignoring case and surrounding whitespace, with its members; empty when there is none. */
    Mono<ArtistDTO> findArtist(String name);

    /**
     * The Bands an Account declared (a Band whose kind a source found is not one) whose name equals {@code name}
     * ignoring case, surrounding and repeated whitespace, punctuation and a leading "The", each with its members, ordered
     * by name then id. Empty when the name has nothing left once normalised, and for a Musician, an unclassified Artist
     * or a Band found by a source.
     */
    Flux<ArtistDTO> findDeclaredBands(String name);
}
