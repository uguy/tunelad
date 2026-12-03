package org.tunelad.track.command;

import java.util.Set;

/**
 * A photo a source found for the Artist of this name (found, not created). Like {@link ClassifyArtist} it carries no
 * account: it is the system's, so it can never take back what an Account chose. The image is stored as an Artist's
 * photo only when it passes the checks of an upload (JPEG, PNG or WebP by its first bytes, at most 2 MB), and only when
 * the Artist has no photo or one found by one of the {@code outranks} sources; a declared photo is never replaced.
 *
 * @param name        the Artist's name
 * @param image       the copied image
 * @param source      the id of the source that found it, recorded as the photo's Provenance
 * @param outranks    the ids of the sources whose found photo this source replaces
 */
public record FillArtistPhoto(String name, byte[] image, String source, Set<String> outranks) implements TrackCommand {

    public FillArtistPhoto {
        outranks = outranks == null ? Set.of() : Set.copyOf(outranks);
    }
}
