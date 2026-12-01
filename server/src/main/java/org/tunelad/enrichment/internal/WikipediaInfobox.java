package org.tunelad.enrichment.internal;

import org.tunelad.track.ArtistKind;

import java.net.URI;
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
            return finding(ArtistKind.BAND, new ArrayList<>(members), infobox);
        }
        return SOLO_BACKGROUNDS.contains(background) ? finding(ArtistKind.MUSICIAN, List.of(), infobox) : null;
    }

    private static ArtistFinding finding(ArtistKind kind, List<String> members, Map<String, String> infobox) {
        var origin = text(infobox.getOrDefault("origin", ""));
        return new ArtistFinding(kind, members, origin.isEmpty() || origin.length() > 120 ? null : origin,
                activeSince(infobox.get("years_active")), instruments(infobox.getOrDefault("instrument", infobox.get("instruments"))),
                website(infobox.get("website")), null, null, null);
    }

    /** The file name of the {@code image} of an {@code Infobox musical artist}; null when there is none or it is not a plain name. */
    static String artistImage(String wikitext) {
        var infobox = infobox(wikitext, "musical[ _]artist");
        return infobox == null ? null : file(infobox.get("image"));
    }

    /** The year an Artist began, from the first year of {@code years_active} such as {@code 1987–present}; null when it does not start with one. */
    static Integer activeSince(String value) {
        if (value == null) {
            return null;
        }
        var plain = LINK.matcher(clean(value)).replaceAll("$1").replaceAll("(?i)\\{\\{\\s*(?:nowrap|nobr)\\s*\\|", "").replace("}}", "");
        var matcher = Pattern.compile("^\\s*((?:18|19|20)\\d{2})(?!\\d)").matcher(plain);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    /** The instruments an {@code instrument} field lists, in lower case, one per link, list item or comma. */
    static List<String> instruments(String value) {
        var instruments = new LinkedHashSet<String>();
        for (var name : names(value)) {
            for (var part : name.split(",")) {
                var instrument = part.strip().toLowerCase(Locale.ROOT);
                if (!instrument.isEmpty() && instrument.length() <= 40) {
                    instruments.add(instrument);
                }
            }
        }
        return new ArrayList<>(instruments);
    }

    private static final Pattern URL_TEMPLATE = Pattern.compile(
            "\\{\\{\\s*(?:url|official[ _]website|official[ _]url)\\s*\\|\\s*(?:1\\s*=\\s*)?([^|{}\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOST = Pattern.compile("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(/\\S*)?$");
    private static final Pattern EXPLICIT_URL = Pattern.compile("(https?://[^\\s\\]|{}<>]+)");

    /**
     * The one website a {@code website} field gives: a {@code {{URL|host}}} or {@code {{Official website|...}}} template
     * (read as https when it names no scheme) or a link with an http(s) address; null when it gives none or several.
     */
    static URI website(String value) {
        if (value == null) {
            return null;
        }
        var clean = clean(value);
        var found = new LinkedHashSet<String>();
        var template = URL_TEMPLATE.matcher(clean);
        while (template.find()) {
            var address = template.group(1);
            if (address.matches("(?i)https?://\\S+")) {
                found.add(address);
            } else if (HOST.matcher(address).matches()) {
                found.add("https://" + address);
            }
        }
        if (found.isEmpty()) {
            var explicit = EXPLICIT_URL.matcher(clean);
            while (explicit.find()) {
                found.add(explicit.group(1));
            }
        }
        if (found.size() != 1) {
            return null;
        }
        try {
            var uri = URI.create(found.iterator().next());
            return uri.getHost() == null ? null : uri;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * The titles of the one {@code Track listing} template of an article, in order, from {@code title1} on. Empty when
     * there is not exactly one such template, a title is missing, empty or built with a template, or a number is skipped.
     */
    static List<String> trackListing(String wikitext) {
        if (wikitext == null) {
            return List.of();
        }
        var cleaned = COMMENT.matcher(wikitext).replaceAll("");
        var starts = Pattern.compile("\\{\\{\\s*track[ _]listing\\s*(?=[|\\n}<])", Pattern.CASE_INSENSITIVE).matcher(cleaned);
        var count = 0;
        while (starts.find()) {
            count++;
        }
        var parameters = count == 1 ? template(wikitext, "track[ _]listing") : null;
        if (parameters == null) {
            return List.of();
        }
        var titles = new ArrayList<String>();
        while (parameters.containsKey("title" + (titles.size() + 1))) {
            var raw = parameters.get("title" + (titles.size() + 1));
            var title = text(raw);
            if (title.isEmpty() || raw.contains("{{")) {
                return List.of();
            }
            titles.add(title);
        }
        var skipped = parameters.keySet().stream().anyMatch(key -> key.matches("title\\d+") && Integer.parseInt(key.substring(5)) > titles.size());
        return skipped ? List.of() : titles;
    }

    /** What an {@code Infobox album} says; null when there is none. */
    static Album album(String wikitext) {
        var infobox = infobox(wikitext, "album");
        if (infobox == null) {
            return null;
        }
        return new Album(text(infobox.getOrDefault("artist", "")), releaseDate(infobox.get("released")), file(infobox.get("cover")));
    }

    /** A file name given as a plain value, without its {@code File:} prefix; null when empty or not a plain name. */
    private static String file(String value) {
        if (value != null && (value.contains("[[") || value.contains("{{"))) {
            return null;
        }
        var file = text(value == null ? "" : value).replaceFirst("(?i)^(file|image):", "").strip();
        return file.isEmpty() || file.contains("|") || file.contains("\n") ? null : file;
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
        return template(wikitext, "infobox[ _]" + type);
    }

    /** The parameters of the first template of this name (a regex), null when the wikitext has none. */
    private static Map<String, String> template(String wikitext, String name) {
        if (wikitext == null) {
            return null;
        }
        var cleaned = COMMENT.matcher(wikitext).replaceAll("");
        var start = Pattern.compile("\\{\\{\\s*" + name + "\\s*(?=[|\\n}<])", Pattern.CASE_INSENSITIVE).matcher(cleaned);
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
