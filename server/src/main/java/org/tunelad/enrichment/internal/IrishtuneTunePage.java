package org.tunelad.enrichment.internal;

import org.jsoup.Jsoup;
import org.tunelad.tune.DanceType;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Strict reading of an irishtune.info tune page ({@code /tune/<id>/}): the {@code Mode} column of its basic musical
 * information table. Pure functions, no I/O. When the page or the mode is not what is expected the answer is empty,
 * never a guess.
 *
 * @param mode the mode as the page shows it, such as {@code E Dorian}
 * @param key  the same key in the notation the Tune's usual key uses, such as {@code Edorian}
 */
record IrishtuneTunePage(String mode, String key) {

    private static final Pattern MODE = Pattern.compile("^([A-G])\\s?([#b♯♭]?)\\s+(Major|Minor|Dorian|Mixolydian|Lydian|Phrygian)$",
            Pattern.CASE_INSENSITIVE);

    /** The site's rhythm abbreviations (see its {@code /rhythm/} page) that name a Dance type; the others are unknown. */
    private static final Map<String, DanceType> RHYTHMS = Map.ofEntries(
            Map.entry("reel", DanceType.REEL),
            Map.entry("jigd", DanceType.JIG),
            Map.entry("jigsl", DanceType.SLIP_JIG),
            Map.entry("hpipe", DanceType.HORNPIPE),
            Map.entry("slide", DanceType.SLIDE),
            Map.entry("polka", DanceType.POLKA),
            Map.entry("waltz", DanceType.WALTZ),
            Map.entry("bdnce", DanceType.BARNDANCE),
            Map.entry("strath", DanceType.STRATHSPEY),
            Map.entry("march", DanceType.MARCH),
            Map.entry("mzrka", DanceType.MAZURKA));

    /** The mode and key of a tune page; empty when the page has none or it cannot be mapped to a key. */
    static Optional<IrishtuneTunePage> parse(String html) {
        if (html == null) {
            return Optional.empty();
        }
        for (var table : Jsoup.parse(html).select("table.datatable")) {
            var headers = table.select("thead th");
            var body = table.selectFirst("tbody > tr");
            for (var i = 0; body != null && i < headers.size(); i++) {
                if (headers.get(i).ownText().strip().equals("Mode") && body.children().size() == headers.size()) {
                    var mode = body.child(i).text().replace(' ', ' ').strip();
                    return key(mode).map(key -> new IrishtuneTunePage(mode, key));
                }
            }
        }
        return Optional.empty();
    }

    /** {@code E Dorian} as {@code Edorian}, {@code F# Minor} as {@code F#minor}; empty for a mode without such a key. */
    static Optional<String> key(String mode) {
        var matcher = MODE.matcher(mode == null ? "" : mode.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        var accidental = matcher.group(2).replace('♯', '#').replace('♭', 'b');
        return Optional.of(matcher.group(1).toUpperCase(Locale.ROOT) + accidental + matcher.group(3).toLowerCase(Locale.ROOT));
    }

    /** The Dance type of a rhythm abbreviation as album pages show it; empty for a rhythm that is none of them. */
    static Optional<DanceType> danceType(String abbreviation) {
        return Optional.ofNullable(abbreviation == null ? null : RHYTHMS.get(abbreviation.strip().toLowerCase(Locale.ROOT)));
    }
}
