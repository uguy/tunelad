package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.tune.DanceType;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/** The strict tune search reading, on a page recorded from irishtune.info. */
class IrishtuneTuneSearchPageTest {

    static String fixture() throws IOException {
        try (var in = IrishtuneTuneSearchPageTest.class.getResourceAsStream("/irishtune/tune-search-cooley.html")) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Test
    void each_row_has_its_rhythm_mode_id_and_most_established_title() throws IOException {
        var page = IrishtuneTuneSearchPage.parse(fixture()).orElseThrow();

        assertThat(page.rows()).containsExactly(
                new IrishtuneTuneSearchPage.Row("Reel", "E Dorian", 391, "Cooley's"),
                new IrishtuneTuneSearchPage.Row("JigD", "D Major", 961, "Seamus Cooley's Jig"),
                new IrishtuneTuneSearchPage.Row("Hpipe", "G Major", 388, "Cooley's Hornpipe"));
    }

    @Test
    void the_usual_key_is_that_of_the_one_tune_of_that_name_and_dance_type() throws IOException {
        var page = IrishtuneTuneSearchPage.parse(fixture()).orElseThrow();

        assertThat(page.key("Cooley's", DanceType.REEL)).contains("Edorian");
        assertThat(page.key("COOLEY'S", DanceType.REEL)).contains("Edorian");
        assertThat(page.key("Cooley's Hornpipe", DanceType.HORNPIPE)).contains("Gmajor");
        // Another Dance type, another name, or no type is no match
        assertThat(page.key("Cooley's", DanceType.JIG)).isEmpty();
        assertThat(page.key("Cooley", DanceType.REEL)).isEmpty();
        assertThat(page.key("Cooley's", null)).isEmpty();
    }

    @Test
    void two_tunes_of_that_name_and_dance_type_are_ambiguous() throws IOException {
        var twice = fixture()
                .replace("<td><abbr title=\"Hornpipe\">Hpipe</abbr></td><td class=\"mode\">G&nbsp;Major</td>", "<td>Reel</td><td class=\"mode\">D&nbsp;Major</td>")
                .replace("<a href=\"/tune/388/\"><span class=\"match\">Cooley's</span> Hornpipe</a>", "<a href=\"/tune/388/\">Cooley's</a>");
        var page = IrishtuneTuneSearchPage.parse(twice).orElseThrow();

        assertThat(page.rows()).filteredOn(row -> row.title().equals("Cooley's")).hasSize(2);
        assertThat(page.key("Cooley's", DanceType.REEL)).isEmpty();
    }

    @Test
    void a_mode_that_is_no_key_gives_none() throws IOException {
        var page = IrishtuneTuneSearchPage.parse(fixture().replace("E&nbsp;Dorian", "E&nbsp;Aeolian")).orElseThrow();

        assertThat(page.key("Cooley's", DanceType.REEL)).isEmpty();
    }

    @Test
    void an_unrecognised_page_is_unknown() throws IOException {
        assertThat(IrishtuneTuneSearchPage.parse("<html><body>No tunes found</body></html>")).isEmpty();
        assertThat(IrishtuneTuneSearchPage.parse(fixture().replace("class=\"mode\"", "class=\"other\""))).isEmpty();
        assertThat(IrishtuneTuneSearchPage.parse(fixture().replace("href=\"/tune/391/\"><span", "href=\"/somewhere/\"><span"))).isEmpty();
        assertThat(IrishtuneTuneSearchPage.parse("")).isEmpty();
        assertThat(IrishtuneTuneSearchPage.parse(null)).isEmpty();
    }
}
