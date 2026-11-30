package org.tunelad.enrichment.internal;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Strict reading of an irishtune.info album search result page ({@code album-search.php?form=musician&value=}): one row
 * per album, with the code of its page, its year, its Artist, its title and its musicians. Pure functions, no I/O. When
 * the layout is not the expected one the answer is empty, never a guess.
 *
 * @param rows the albums the search lists, possibly none
 */
record IrishtuneSearchPage(List<Row> rows) {

    /**
     * One album of the results.
     *
     * @param code      the opaque code of the album page, such as {@code Drv+3} (page {@code /album/Drv+3/})
     * @param year      the year the material was recorded, as the site gives it
     * @param artist    the Artist name
     * @param title     the Album title
     * @param musicians the musicians with their instruments, as one text
     */
    record Row(String code, int year, String artist, String title, String musicians) {
    }

    /** The longest search value the site's form accepts. */
    static final int MAX_VALUE = 15;

    private static final Pattern CODE = Pattern.compile("^(?:/?album/)?([^/?#\\s]+)/?$");

    /** The rows of a results page; empty when the page is not one, or a row is not as expected. */
    static Optional<IrishtuneSearchPage> parse(String html) {
        if (html == null) {
            return Optional.empty();
        }
        var document = Jsoup.parse(html);
        if (document.select("h2:containsOwn(Album Search Results)").isEmpty()) {
            return Optional.empty();
        }
        var rows = new ArrayList<Row>();
        for (var tr : document.select("table.datatable tbody > tr")) {
            var row = row(tr);
            if (row == null) {
                return Optional.empty();
            }
            rows.add(row);
        }
        return Optional.of(new IrishtuneSearchPage(List.copyOf(rows)));
    }

    private static Row row(Element tr) {
        var cells = tr.children();
        var link = cells.size() == 3 ? cells.get(0).selectFirst("td.button > a[href]") : null;
        var code = link == null ? null : CODE.matcher(link.attr("href"));
        var year = cells.size() == 3 && cells.get(1).text().strip().matches("\\d{4}") ? Integer.valueOf(cells.get(1).text().strip()) : null;
        var title = cells.size() == 3 ? cells.get(2).selectFirst("i") : null;
        if (code == null || !code.matches() || year == null || title == null || title.text().isBlank()) {
            return null;
        }
        var artist = new StringBuilder();
        var musicians = new StringBuilder();
        var afterTitle = false;
        for (var node : cells.get(2).childNodes()) {
            if (node == title) {
                afterTitle = true;
            } else {
                var text = node instanceof TextNode t ? t.getWholeText() : node instanceof Element e ? e.text() : "";
                (afterTitle ? musicians : artist).append(text);
            }
        }
        var name = artist.toString().replace(' ', ' ').strip().replaceFirst("\\.$", "").strip();
        if (name.isEmpty()) {
            return null;
        }
        return new Row(code.group(1), year, name, title.text().strip(),
                musicians.toString().replace(' ', ' ').replaceAll("\\s+", " ").strip().replaceFirst("^\\.\\s*", ""));
    }

    /**
     * The only row for this Artist and Album title, comparing them as {@link WikipediaInfobox#normalize} does (case,
     * accents, punctuation and a leading "The" ignored); empty when none matches or several do.
     */
    Optional<Row> find(String artist, String title) {
        var wantedArtist = WikipediaInfobox.normalize(artist);
        var wantedTitle = WikipediaInfobox.normalize(title);
        if (wantedArtist.isEmpty() || wantedTitle.isEmpty()) {
            return Optional.empty();
        }
        var matches = rows.stream().filter(row -> WikipediaInfobox.normalize(row.artist()).equals(wantedArtist)
                && WikipediaInfobox.normalize(row.title()).equals(wantedTitle)).toList();
        return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }

    /**
     * The value to search an Artist by: the form accepts at most {@value #MAX_VALUE} characters, so a longer name is cut
     * (the rows are then filtered on the full name by {@link #find}). Not URL-encoded.
     */
    static String searchValue(String artist) {
        var name = artist == null ? "" : artist.strip();
        return name.length() <= MAX_VALUE ? name : name.substring(0, MAX_VALUE).strip();
    }
}
