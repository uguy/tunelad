package org.tunelad.track.command;

import org.tunelad.track.ArtistKind;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An Artist, and what a source found about it. Like {@link ApplyTags} it carries no account: it is the system's, so it
 * can never take back what an Account chose. The Artist is the one of this name, ignoring case and surrounding
 * whitespace, created when absent. The kind is set only when the Artist is unclassified or its kind was found by one of
 * the {@code outranks} sources; a declared kind is never changed. The members are stored, as Musicians found by the
 * source, only when the Artist is a Band whose members are none or found by one of the {@code outranks} sources; a
 * member that is a Band or the Band itself is skipped. The origin, the year, the instruments, the bio and the website
 * follow the rule of the kind: each is set only when empty or found by one of the {@code outranks} sources, and a
 * declared one is never changed.
 *
 * @param name     the Artist's name
 * @param kind     the kind found; null when the source does not know
 * @param members  the names of the Band's members found; null or empty when unknown
 * @param origin   where the Artist is from; null or blank when unknown
 * @param activeSince the year the Artist started; null when unknown
 * @param instruments the instruments played; null or empty when unknown
 * @param bio      a biography; null or blank when unknown
 * @param bioUrl   the article the bio is an extract of; null when it is not one
 * @param website  an http or https URL; null or blank when unknown
 * @param memberYears the years of membership of the members it dates, by member name (ignoring case and whitespace); stored with the members
 * @param source   the id of the source that found the values, recorded as their Provenance
 * @param outranks the ids of the sources whose found values this source replaces
 */
public record ClassifyArtist(String name, ArtistKind kind, List<String> members, String origin, Integer activeSince,
                             List<String> instruments, String bio, String bioUrl, String website,
                             Map<String, Years> memberYears, String source, Set<String> outranks) implements TrackCommand {

    /** The years a member belonged to a Band; null when unknown, and for the end also when still a member. */
    public record Years(Integer from, Integer until) {
    }

    public ClassifyArtist {
        members = members == null ? List.of() : List.copyOf(members);
        instruments = instruments == null ? List.of() : List.copyOf(instruments);
        memberYears = memberYears == null ? Map.of() : Map.copyOf(memberYears);
        outranks = outranks == null ? Set.of() : Set.copyOf(outranks);
    }

    /** A finding without a bio credit or member years. */
    public ClassifyArtist(String name, ArtistKind kind, List<String> members, String origin, Integer activeSince,
                          List<String> instruments, String bio, String website, String source, Set<String> outranks) {
        this(name, kind, members, origin, activeSince, instruments, bio, null, website, null, source, outranks);
    }

    /** A finding of a kind and members only. */
    public ClassifyArtist(String name, ArtistKind kind, List<String> members, String source, Set<String> outranks) {
        this(name, kind, members, null, null, null, null, null, null, null, source, outranks);
    }
}
