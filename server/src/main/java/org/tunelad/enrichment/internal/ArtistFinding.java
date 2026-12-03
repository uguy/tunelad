package org.tunelad.enrichment.internal;

import org.tunelad.track.ArtistKind;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * What a source found for an Artist; a null part and an empty list or map are unknown.
 *
 * @param members        the names of the Band's members
 * @param origin         where the Artist comes from, such as {@code Donegal}
 * @param activeSince    the year the Artist began
 * @param instruments    the instruments played, in lower case
 * @param website        the official website
 * @param photo          where the source serves a photo from; the app copies it, it never references it
 * @param memberYears    the years of membership of the members that the source dates, by member name
 * @param wikipediaTitle the title of the English Wikipedia article about the Artist
 */
record ArtistFinding(ArtistKind kind, List<String> members, String origin, Integer activeSince, List<String> instruments,
                     URI website, URI photo, Map<String, MemberYears> memberYears, String wikipediaTitle) {

    /**
     * The years a member belonged to a Band.
     *
     * @param from  the first year, null when unknown
     * @param until the last year, null when unknown or still a member
     */
    record MemberYears(Integer from, Integer until) {
    }

    ArtistFinding {
        members = members == null ? List.of() : List.copyOf(members);
        instruments = instruments == null ? List.of() : List.copyOf(instruments);
        memberYears = memberYears == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(memberYears));
    }

    /** A finding of the kind and the members alone. */
    ArtistFinding(ArtistKind kind, List<String> members) {
        this(kind, members, null, null, null, null, null, null, null);
    }

    ArtistFinding withPhoto(URI photo) {
        return new ArtistFinding(kind, members, origin, activeSince, instruments, website, photo, memberYears, wikipediaTitle);
    }

    ArtistFinding withWikipediaTitle(String title) {
        return new ArtistFinding(kind, members, origin, activeSince, instruments, website, photo, memberYears, title);
    }

    boolean isEmpty() {
        return kind == null && members.isEmpty() && origin == null && activeSince == null && instruments.isEmpty()
                && website == null && photo == null && memberYears.isEmpty() && wikipediaTitle == null;
    }
}
