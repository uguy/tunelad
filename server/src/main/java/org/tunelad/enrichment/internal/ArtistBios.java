package org.tunelad.enrichment.internal;

import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The words of an Artist's short bio: the shortening of a found extract, and the generator of a bio from the known
 * details, a plain function with a fixed English template per kind (no model is called).
 */
final class ArtistBios {

    /** The longest bio, in characters. */
    static final int MAX = 400;

    private static final Pattern SENTENCE_END = Pattern.compile("[.!?](?=\\s|$)");

    /** The most members or bands a generated bio names. */
    private static final int NAMED = 5;

    private ArtistBios() {
    }

    /**
     * The extract in one paragraph of at most {@value #MAX} characters, cut at the end of a sentence; empty when it is
     * blank or its first sentence is longer than that.
     */
    static Optional<String> shorten(String extract) {
        if (extract == null) {
            return Optional.empty();
        }
        var text = extract.strip().replaceAll("\\s+", " ");
        if (text.isEmpty()) {
            return Optional.empty();
        }
        if (text.length() <= MAX) {
            return Optional.of(text);
        }
        var matcher = SENTENCE_END.matcher(text.substring(0, MAX));
        int end = -1;
        while (matcher.find()) {
            // The sentence must really end there: the next character is a space or the cut itself is at a space
            if (matcher.end() == MAX || text.charAt(matcher.end()) == ' ') {
                end = matcher.end();
            }
        }
        return end < 0 ? Optional.empty() : Optional.of(text.substring(0, end));
    }

    /**
     * One or two sentences from what is known of the Artist, such as "Michael McGoldrick is a flute and uilleann pipes
     * player from Manchester, England, active since 1990."; empty when nothing is known (no kind, instruments, origin,
     * year, members or bands).
     */
    static Optional<String> generate(ArtistDTO artist) {
        var instruments = artist.instruments() == null ? List.<String>of() : artist.instruments();
        var origin = artist.origin() == null || artist.origin().isBlank() ? null : artist.origin().strip();
        var related = (artist.kind() == ArtistKind.BAND ? artist.members() : artist.bands());
        if (artist.kind() == null && instruments.isEmpty() && origin == null && artist.activeSince() == null && related.isEmpty()) {
            return Optional.empty();
        }
        var noun = !instruments.isEmpty() && artist.kind() != ArtistKind.BAND ? article(instruments.get(0)) + " " + names(instruments) + " player"
                : artist.kind() == ArtistKind.BAND ? "a band" : artist.kind() == ArtistKind.MUSICIAN ? "a musician" : "an artist";
        var text = new StringBuilder(artist.name()).append(" is ").append(noun);
        if (origin != null) {
            text.append(" from ").append(origin);
        }
        if (artist.activeSince() != null) {
            text.append(", active since ").append(artist.activeSince());
        }
        text.append('.');
        if (!related.isEmpty()) {
            var named = related.stream().limit(NAMED).map(ArtistDTO.Ref::name).toList();
            text.append(artist.kind() == ArtistKind.BAND ? " Its members include " : " " + artist.name() + " has played with ")
                    .append(names(named)).append('.');
        }
        return Optional.of(text.toString());
    }

    /** "a" or "an" before the word. */
    private static String article(String word) {
        return "aeiou".indexOf(Character.toLowerCase(word.strip().charAt(0))) >= 0 ? "an" : "a";
    }

    /** "a", "a and b", "a, b and c". */
    private static String names(List<String> names) {
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }
}
