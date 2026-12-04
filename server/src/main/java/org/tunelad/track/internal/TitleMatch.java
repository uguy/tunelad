package org.tunelad.track.internal;

import java.util.Locale;
import java.util.Set;

/**
 * How two Track titles are compared. Each operation is the rule of one caller, and a blank title never matches: the
 * exact form ignores case, punctuation and whitespace; the number-less form also drops a leading track number, as file
 * names have.
 */
public final class TitleMatch {

    private TitleMatch() {
    }

    /** Whether nothing is left of the title to compare exactly. */
    public static boolean isBlank(String title) {
        return normalised(title).isEmpty();
    }

    /** Whether nothing is left of the title to compare once its track number is dropped. */
    public static boolean isNumberlessBlank(String title) {
        return normalisedTitle(title).isEmpty();
    }

    /** Equal once a leading track number ("01 ", "2. ", "03 - ") is dropped from both. */
    public static boolean isNumberlessMatch(String a, String b) {
        var wanted = normalisedTitle(a);
        return !wanted.isEmpty() && wanted.equals(normalisedTitle(b));
    }

    /** Equal ignoring case, punctuation and whitespace; a leading track number counts. */
    public static boolean isExactMatch(String a, String b) {
        var wanted = normalised(a);
        return !wanted.isEmpty() && wanted.equals(normalised(b));
    }

    /**
     * Notes the title of a Track already on the Album: a file uploaded as its own Track is titled "01 Five and Drive",
     * and a listed "Five and Drive" is that Track, so both forms are known.
     */
    public static void rememberExisting(Set<String> known, String title) {
        add(known, normalised(title));
        add(known, normalisedTitle(title));
    }

    /** Notes the title of a Track just added, in the exact form only. */
    public static void rememberAdded(Set<String> known, String title) {
        add(known, normalised(title));
    }

    /** Whether the entry's title is a remembered one, in either form. */
    public static boolean isKnownIn(Set<String> known, String title) {
        var exact = normalised(title);
        var numberless = normalisedTitle(title);
        return !exact.isEmpty() && known.contains(exact) || !numberless.isEmpty() && known.contains(numberless);
    }

    private static void add(Set<String> known, String form) {
        if (!form.isEmpty()) {
            known.add(form);
        }
    }

    private static String normalised(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String normalisedTitle(String text) {
        return normalised(text == null ? null : text.replaceFirst("^\\s*\\d{1,3}(?:\\s*[-.):]\\s*|\\s+)(?=\\S)", ""));
    }
}
