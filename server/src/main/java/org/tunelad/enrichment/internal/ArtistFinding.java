package org.tunelad.enrichment.internal;

import org.tunelad.track.ArtistKind;

import java.util.List;

/**
 * What a source found for an Artist; a null kind and no members are unknown.
 *
 * @param members the names of the Band's members
 */
record ArtistFinding(ArtistKind kind, List<String> members) {

    ArtistFinding {
        members = members == null ? List.of() : List.copyOf(members);
    }

    boolean isEmpty() {
        return kind == null && members.isEmpty();
    }
}
