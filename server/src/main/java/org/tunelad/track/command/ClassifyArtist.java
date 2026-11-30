package org.tunelad.track.command;

import org.tunelad.track.ArtistKind;

import java.util.List;
import java.util.Set;

/**
 * An Artist, and what a source found about it. Like {@link ApplyTags} it carries no account: it is the system's, so it
 * can never take back what an Account chose. The Artist is the one of this name, ignoring case and surrounding
 * whitespace, created when absent. The kind is set only when the Artist is unclassified or its kind was found by one of
 * the {@code outranks} sources; a declared kind is never changed. The members are stored, as Musicians found by the
 * source, only when the Artist is a Band whose members are none or found by one of the {@code outranks} sources; a
 * member that is a Band or the Band itself is skipped.
 *
 * @param name     the Artist's name
 * @param kind     the kind found; null when the source does not know
 * @param members  the names of the Band's members found; null or empty when unknown
 * @param source   the id of the source that found the values, recorded as their Provenance
 * @param outranks the ids of the sources whose found values this source replaces
 */
public record ClassifyArtist(String name, ArtistKind kind, List<String> members, String source,
                             Set<String> outranks) implements TrackCommand {

    public ClassifyArtist {
        members = members == null ? List.of() : List.copyOf(members);
        outranks = outranks == null ? Set.of() : Set.copyOf(outranks);
    }
}
