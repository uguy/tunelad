package org.tunelad.track.internal;

import org.tunelad.track.ArtistKind;

/**
 * An Artist, shared by the tracks that name it. Its id is null until it is stored; its kind is null until classified.
 *
 * @param kindSource the source that found the kind; null when an Account set it (declared) or it has none
 */
public record Artist(String id, String name, ArtistKind kind, String kindSource) {

    public Artist(String id, String name, ArtistKind kind) {
        this(id, name, kind, null);
    }
}
