package org.tunelad.enrichment.internal;

import org.tunelad.track.ArtistKind;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strict reading of the lead wikitext of a Wikipedia article: its {@code Infobox musical artist} and
 * {@code Infobox album}. Pure functions, no I/O. When the wikitext is not what is expected the answer is "unknown"
 * (null, empty or a null part), never a guess.
 */
final class WikipediaInfobox {

    /** What an {@code Infobox album} says: a null part is unknown. */
    record Album(String artist, LocalDate releaseDate, String cover) {
    }

    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern REF = Pattern.compile("<ref[^>/]*/>|<ref[^>]*>.*?</ref>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK = Pattern.compile("\\[\\[(?:[^\\]|\\[]*\\|)?([^\\]\\[]*)]]");
    private static final Pattern INNER_TEMPLATE = Pattern.compile("\\{\\{([^{}]*)}}");
    private static final Pattern BREAK = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern PARENTHETICAL = Pattern.compile("\\([^)]*\\)");
    private static final Pattern DATE_TEMPLATE = Pattern.compile(
            "\\{\\{\\s*(?:start[ _]date(?:[ _]and[ _]age)?|release[ _]date)\\s*((?:\\|[^{}]*)?)}}", Pattern.CASE_INSENSITIVE);
    private static final Pattern DAY_MONTH_YEAR = Pattern.compile("\\b(\\d{1,2})\\s+([A-Za-z]{3,9})\\.?,?\\s+(\\d{4})\\b");
    private static final Pattern MONTH_DAY_YEAR = Pattern.compile("\\b([A-Za-z]{3,9})\\.?\\s+(\\d{1,2}),?\\s+(\\d{4})\\b");
    private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Set<String> LISTS = Set.of("hlist", "plainlist", "flatlist", "ubl", "unbulleted list", "collapsible list");
    private static final Set<String> SOLO_BACKGROUNDS = Set.of("solo_singer", "non_vocal_instrumentalist");

    private WikipediaInfobox() {
    }

    /** The Artist an {@code Infobox musical artist} describes; null when there is none or its kind is not clear. */
    static ArtistFinding artist(String wikitext) {
        var infobox = infobox(wikitext, "musical[ _]artist");
        if (infobox == null) {
            return null;
        }
        var background = text(infobox.getOrDefault("background", "")).toLowerCase(Locale.ROOT);
        if (background.equals("group_or_band")) {
            var members = new LinkedHashSet<String>();
            members.addAll(names(infobox.get("current_members")));
            members.addAll(names(infobox.get("past_members")));
            return new ArtistFinding(ArtistKind.BAND, new ArrayList<>(members));
        }
        return SOLO_BACKGROUNDS.contains(background) ? new ArtistFinding(ArtistKind.MUSICIAN, List.of()) : null;
    }

    /** What an {@code Infobox album} says; null when there is none. */
    static Album album(String wikitext) {
        var infobox = infobox(wikitext, "album");
        if (infobox == null) {
            return null;
        }
        var cover = text(infobox.getOrDefault("cover", "")).replaceFirst("(?i)^(file|image):", "").strip();
        return new Album(text(infobox.getOrDefault("artist", "")), releaseDate(infobox.get("released")),
                cover.isEmpty() || cover.contains("|") || cover.contains("\n") ? null : cover);
    }

    /** A page title or name reduced to what must be equal for them to name the same thing. */
    static String normalize(String name) {
        var withoutParenthetical = name == null ? "" : name.replaceFirst("\\s*\\([^)]*\\)\\s*$", "");
        var plain = Normalizer.normalize(withoutParenthetical, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
        return plain.startsWith("the ") ? plain.substring(4) : plain;
    }

    /** The first complete date in an infobox {@code released} value; years and months alone are ignored. */
    static LocalDate releaseDate(String value) {
        if (value == null) {
            return null;
        }
        var clean = clean(value);
        var template = DATE_TEMPLATE.matcher(clean);
        while (template.find()) {
            var numbers = new ArrayList<Integer>();
            for (var argument : template.group(1).split("\\|")) {
                var stripped = argument.strip();
                if (stripped.matches("\\d{1,4}")) {
                    numbers.add(Integer.parseInt(stripped));
                }
            }
            if (numbers.size() >= 3) {
                var date = date(numbers.get(0), numbers.get(1), numbers.get(2));
                if (date != null) {
                    return date;
                }
            }
        }
        var plain = LINK.matcher(clean).replaceAll("$1");
        var iso = ISO.matcher(plain);
        if (iso.find()) {
            return date(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
        }
        var dayFirst = DAY_MONTH_YEAR.matcher(plain);
        if (dayFirst.find() && month(dayFirst.group(2)) != null) {
            return date(Integer.parseInt(dayFirst.group(3)), month(dayFirst.group(2)), Integer.parseInt(dayFirst.group(1)));
        }
        var monthFirst = MONTH_DAY_YEAR.matcher(plain);
        if (monthFirst.find() && month(monthFirst.group(1)) != null) {
            return date(Integer.parseInt(monthFirst.group(3)), month(monthFirst.group(1)), Integer.parseInt(monthFirst.group(2)));
        }
        return null;
    }

    private static Integer month(String name) {
        var lower = name.toLowerCase(Locale.ROOT);
        for (var month : Month.values()) {
            var full = month.name().toLowerCase(Locale.ROOT);
            if (lower.length() >= 3 && full.startsWith(lower)) {
                return month.getValue();
            }
        }
        return null;
    }

    private static LocalDate date(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** The names a members field lists: one per link, list item or {@code hlist} entry, notes and dates removed. */
    static List<String> names(String value) {
        if (value == null) {
            return List.of();
        }
        var text = LINK.matcher(clean(value)).replaceAll("$1");
        // Innermost templates first: a list template gives its entries, any other one is dropped
        for (var matcher = INNER_TEMPLATE.matcher(text); matcher.find(); matcher = INNER_TEMPLATE.matcher(text)) {
            var parts = matcher.group(1).split("\\|", -1);
            var entries = LISTS.contains(parts[0].strip().toLowerCase(Locale.ROOT).replace('_', ' '))
                    ? String.join("\n", java.util.Arrays.asList(parts).subList(1, parts.length)) : "";
            text = text.substring(0, matcher.start()) + entries.replace("{", "").replace("}", "") + text.substring(matcher.end());
        }
        var names = new LinkedHashSet<String>();
        for (var line : BREAK.matcher(text).replaceAll("\n").split("\n")) {
            var name = PARENTHETICAL.matcher(TAG.matcher(line).replaceAll("")).replaceAll("")
                    .replaceFirst("^[*#:;\\s]+", "").strip();
            if (!name.isEmpty() && name.length() <= 80 && !name.contains("=") && !name.contains("|")
                    && !name.contains("{") && !name.contains("[")) {
                names.add(name);
            }
        }
        return new ArrayList<>(names);
    }

    private static String clean(String wikitext) {
        return REF.matcher(COMMENT.matcher(wikitext).replaceAll("")).replaceAll("");
    }

    /** A plain value: links reduced to their text, notes, tags and templates removed. */
    private static String text(String value) {
        var text = LINK.matcher(clean(value)).replaceAll("$1");
        for (var matcher = INNER_TEMPLATE.matcher(text); matcher.find(); matcher = INNER_TEMPLATE.matcher(text)) {
            text = text.substring(0, matcher.start()) + text.substring(matcher.end());
        }
        return TAG.matcher(text).replaceAll("").replaceAll("\\s+", " ").strip();
    }

    /** The parameters of the first infobox of this type, null when the wikitext has none. */
    private static Map<String, String> infobox(String wikitext, String type) {
        if (wikitext == null) {
            return null;
        }
        var cleaned = COMMENT.matcher(wikitext).replaceAll("");
        var start = Pattern.compile("\\{\\{\\s*infobox[ _]" + type + "\\s*(?=[|\\n}<])", Pattern.CASE_INSENSITIVE).matcher(cleaned);
        if (!start.find()) {
            return null;
        }
        var body = new StringBuilder();
        var parameters = new LinkedHashMap<String, String>();
        var depth = 0;
        var closed = false;
        for (var i = start.start(); i < cleaned.length() && !closed; i++) {
            var c = cleaned.charAt(i);
            var next = i + 1 < cleaned.length() ? cleaned.charAt(i + 1) : '\0';
            if ((c == '{' || c == '[') && next == c) {
                depth++;
                if (i != start.start()) {
                    body.append(c).append(next);
                }
                i++;
            } else if ((c == '}' || c == ']') && next == c) {
                depth--;
                if (depth == 0) {
                    closed = true;
                } else {
                    body.append(c).append(next);
                }
                i++;
            } else {
                body.append(c);
            }
        }
        if (!closed) {
            return null;
        }
        // Split at the pipes that are not inside a nested template or link
        var field = new StringBuilder();
        var nested = 0;
        var header = true;
        for (var i = 0; i < body.length(); i++) {
            var c = body.charAt(i);
            var next = i + 1 < body.length() ? body.charAt(i + 1) : '\0';
            if ((c == '{' || c == '[') && next == c) {
                nested++;
                field.append(c).append(next);
                i++;
            } else if ((c == '}' || c == ']') && next == c) {
                nested--;
                field.append(c).append(next);
                i++;
            } else if (c == '|' && nested == 0) {
                if (!header) {
                    put(parameters, field.toString());
                }
                header = false;
                field.setLength(0);
            } else {
                field.append(c);
            }
        }
        if (!header) {
            put(parameters, field.toString());
        }
        return parameters;
    }

    private static void put(Map<String, String> parameters, String field) {
        var equals = field.indexOf('=');
        if (equals > 0) {
            parameters.putIfAbsent(field.substring(0, equals).strip().toLowerCase(Locale.ROOT), field.substring(equals + 1).strip());
        }
    }
}
