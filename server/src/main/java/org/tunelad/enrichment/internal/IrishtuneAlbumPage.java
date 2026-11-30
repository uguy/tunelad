package org.tunelad.enrichment.internal;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Strict reading of an irishtune.info album page ({@code /album/<code>/}): the {@code Basic album data} table, the
 * track table and the {@code MusicAlbum} JSON-LD. Pure functions, no I/O. When the layout is not the expected one the
 * answer is empty, never a guess.
 *
 * @param artist   the Artist name
 * @param title    the Album title
 * @param year     the year of release, null when unknown
 * @param cover    the cover image, null when unknown
 * @param musicians the names of the musicians, without their instruments
 * @param tracks   the Tunes of each track that lists some, in order
 */
record IrishtuneAlbumPage(String artist, String title, Integer year, URI cover, List<String> musicians, List<Track> tracks) {

    /** The Tunes of a track, in order. The label is the site's: {@code 3}, or {@code 1.1} on a multi-disc album. */
    record Track(String label, List<Tune> tunes) {
    }

    /**
     * One Tune of a track as irishtune.info identifies it.
     *
     * @param position the place in the track, from 1
     * @param rhythm   the site's rhythm abbreviation, such as {@code Reel} or {@code JigD}
     * @param tuneId   the irishtune.info tune id
     * @param title    the most established title
     */
    record Tune(int position, String rhythm, int tuneId, String title) {
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern TUNE_LINK = Pattern.compile("^/tune/(\\d+)/$");
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)((?:18|19|20)\\d{2})(?!\\d)");

    /** The page's content; empty when the html is not an album page as expected. */
    static Optional<IrishtuneAlbumPage> parse(String html) {
        if (html == null) {
            return Optional.empty();
        }
        var document = Jsoup.parse(html);
        var basic = document.select("table.datatable:has(caption:matchesOwn(^Basic album data$))").first();
        var table = document.select("table.albumtable").first();
        if (basic == null || table == null) {
            return Optional.empty();
        }
        var artist = value(basic, "Artist Name");
        var title = value(basic, "Album Title");
        var tracks = tracks(table);
        if (artist == null || title == null || tracks == null) {
            return Optional.empty();
        }
        var json = albumJson(document);
        var year = year(json == null ? null : json.path("datePublished").asText(null));
        if (year == null) {
            var notes = basic.select("td.notes").first();
            year = notes == null ? null : year(notes.text());
        }
        return Optional.of(new IrishtuneAlbumPage(artist, title, year, cover(json), musicians(value(basic, "Musicians")), tracks));
    }

    /** The names in a {@code Name (instrument, instrument), Name (...)} list: split at the commas outside parentheses. */
    static List<String> musicians(String value) {
        var names = new ArrayList<String>();
        if (value == null) {
            return names;
        }
        var depth = 0;
        var name = new StringBuilder();
        for (var c : value.toCharArray()) {
            if (c == '(') {
                depth++;
            } else if (c == ')' && depth > 0) {
                depth--;
            } else if (c == ',' && depth == 0) {
                add(names, name.toString());
                name.setLength(0);
            } else if (depth == 0) {
                name.append(c);
            }
        }
        add(names, name.toString());
        return names;
    }

    private static void add(List<String> names, String name) {
        var stripped = name.replace(' ', ' ').replaceAll("\\s+", " ").strip();
        if (!stripped.isEmpty() && !names.contains(stripped)) {
            names.add(stripped);
        }
    }

    /** The text of the cell next to the row label, null when there is no such non-empty row. */
    private static String value(Element basic, String label) {
        for (var row : basic.select("tr")) {
            var cells = row.children();
            if (cells.size() == 2 && cells.get(0).text().replace(' ', ' ').strip().equals(label)) {
                var text = cells.get(1).text().replace(' ', ' ').strip();
                return text.isEmpty() ? null : text;
            }
        }
        return null;
    }

    /** The tracks of the table; null when a row is not as expected. */
    private static List<Track> tracks(Element table) {
        var tracks = new ArrayList<Track>();
        var tunes = (List<Tune>) null;
        var label = (String) null;
        for (var row : table.select("tbody > tr")) {
            var cells = row.children();
            if (cells.size() != 5) {
                return null;
            }
            if (cells.get(0).hasClass("mergeCell") && tunes != null) {
                // The next Tune of the same track
            } else if (cells.get(0).hasClass("datamed")) {
                label = cells.get(0).text().strip();
                tunes = new ArrayList<>();
                tracks.add(new Track(label, tunes));
            } else {
                return null;
            }
            var link = cells.get(3).selectFirst("a[href]");
            var id = link == null ? null : TUNE_LINK.matcher(link.attr("href"));
            var position = integer(cells.get(1).textNodes().isEmpty() ? "" : cells.get(1).textNodes().get(0).text());
            var rhythm = cells.get(2).text().strip();
            if (label == null || !label.matches("\\d{1,3}(\\.\\d{1,3})?") || position < 1 || id == null || !id.matches() || rhythm.isEmpty() || link.text().isBlank()) {
                return null;
            }
            tunes.add(new Tune(position, rhythm, Integer.parseInt(id.group(1)), link.text().strip()));
        }
        return tracks.isEmpty() ? null : tracks;
    }

    private static int integer(String text) {
        var digits = text.strip();
        return digits.matches("\\d{1,4}") ? Integer.parseInt(digits) : 0;
    }

    private static JsonNode albumJson(Document document) {
        for (var script : document.select("script[type=application/ld+json]")) {
            try {
                var root = JSON.readTree(script.data());
                var candidates = root.has("@graph") ? root.path("@graph") : JSON.createArrayNode().add(root);
                for (var candidate : candidates) {
                    if ("MusicAlbum".equals(candidate.path("@type").asText())) {
                        return candidate;
                    }
                }
            } catch (RuntimeException e) {
                // Not JSON: ignore this block
            }
        }
        return null;
    }

    private static Integer year(String text) {
        if (text == null) {
            return null;
        }
        var matcher = YEAR.matcher(text);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private static URI cover(JsonNode json) {
        var image = json == null ? null : json.path("image").asText(null);
        try {
            var uri = image == null ? null : URI.create(image.strip());
            return uri != null && uri.getHost() != null && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) ? uri : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
