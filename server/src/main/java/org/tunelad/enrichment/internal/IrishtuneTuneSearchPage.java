package org.tunelad.enrichment.internal;

import org.jsoup.Jsoup;
import org.tunelad.tune.DanceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Strict reading of an irishtune.info tune search result page ({@code search.php?lookfor=words&term=&type=any}): one row
 * per tune with its rhythm, its key (the site calls it the mode), the id of its page and its most established title.
 * Pure functions, no I/O. When the layout is not the expected one the answer is empty, never a guess.
 *
 * @param rows the tunes the search lists
 */
record IrishtuneTuneSearchPage(List<Row> rows) {

    /**
     * One tune of the results.
     *
     * @param rhythm the site's rhythm abbreviation, such as {@code Reel}
     * @param mode   the mode as the page shows it, such as {@code E Dorian}
     * @param tuneId the irishtune.info tune id
     * @param title  the most established title
     */
    record Row(String rhythm, String mode, int tuneId, String title) {
    }

    /** The longest search term the site's form accepts. */
    static final int MAX_TERM = 50;

    private static final Pattern TUNE_LINK = Pattern.compile("^/tune/(\\d+)/$");

    /** The rows of a results page; empty when the page has no results table, or a row is not as expected. */
    static Optional<IrishtuneTuneSearchPage> parse(String html) {
        if (html == null) {
            return Optional.empty();
        }
        var table = Jsoup.parse(html).selectFirst("table#results.datatable");
        if (table == null) {
            return Optional.empty();
        }
        var rows = new ArrayList<Row>();
        for (var tr : table.select("tbody > tr")) {
            var cells = tr.children();
            if (cells.size() != 5 || !cells.get(2).hasClass("mode") || !cells.get(4).hasClass("ti")) {
                return Optional.empty();
            }
            var link = cells.get(4).selectFirst("a[href]");
            var id = link == null ? null : TUNE_LINK.matcher(link.attr("href"));
            var rhythm = cells.get(1).text().strip();
            var mode = cells.get(2).text().replace(' ', ' ').strip();
            if (id == null || !id.matches() || link.text().isBlank() || rhythm.isEmpty() || mode.isEmpty()) {
                return Optional.empty();
            }
            rows.add(new Row(rhythm, mode, Integer.parseInt(id.group(1)), link.text().strip()));
        }
        return rows.isEmpty() ? Optional.empty() : Optional.of(new IrishtuneTuneSearchPage(List.copyOf(rows)));
    }

    /**
     * The usual key of the only tune of this name (compared as {@link WikipediaInfobox#normalize} does) and Dance type;
     * empty when none matches, several do, or its mode is no key.
     */
    Optional<String> key(String name, DanceType type) {
        var wanted = WikipediaInfobox.normalize(name);
        if (wanted.isEmpty() || type == null) {
            return Optional.empty();
        }
        var matches = rows.stream().filter(row -> WikipediaInfobox.normalize(row.title()).equals(wanted)
                && IrishtuneTunePage.danceType(row.rhythm()).filter(type::equals).isPresent()).toList();
        return matches.size() == 1 ? IrishtuneTunePage.key(matches.get(0).mode()) : Optional.empty();
    }

    /** The term to search a Tune by: the form accepts at most {@value #MAX_TERM} characters, so a longer name is cut. */
    static String searchTerm(String name) {
        var term = name.strip();
        return term.length() <= MAX_TERM ? term : term.substring(0, MAX_TERM).strip();
    }
}
