package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/** The strict search page reading and the choice of one album, on a page recorded from irishtune.info. */
class IrishtuneSearchPageTest {

    private static IrishtuneSearchPage dervish() throws IOException {
        return IrishtuneSearchPage.parse(IrishtuneAlbumPageTest.fixture("search-dervish.html")).orElseThrow();
    }

    @Test
    void a_results_page_gives_a_row_per_album() throws IOException {
        var rows = dervish().rows();

        assertThat(rows).hasSize(5);
        var third = rows.get(2);
        assertThat(third.code()).isEqualTo("Drv+3");
        assertThat(third.year()).isEqualTo(1996);
        assertThat(third.artist()).isEqualTo("Dervish");
        assertThat(third.title()).isEqualTo("At the End of the Day");
        assertThat(third.musicians()).startsWith("Cathy Jordan (vocals, bodhrán, bones)").endsWith("Brian McDonagh (mandola, bassola, mandolin, guitar).")
                .doesNotStartWith(".");
        assertThat(rows).extracting(IrishtuneSearchPage.Row::title).contains("Midsummer's Night");
    }

    @Test
    void the_row_of_an_exact_artist_and_title_is_found() throws IOException {
        assertThat(dervish().find("Dervish", "Live in Palma")).map(IrishtuneSearchPage.Row::code).contains("Drv+4");
    }

    @Test
    void case_accents_punctuation_and_a_leading_the_are_ignored() throws IOException {
        assertThat(dervish().find("The Dervish", "AT THE END OF THE DAY!")).map(IrishtuneSearchPage.Row::code).contains("Drv+3");
        assertThat(dervish().find("dervísh", "MIDSUMMER'S night")).map(IrishtuneSearchPage.Row::code).contains("Drv+5");
        assertThat(dervish().find("Dervish", "The Live in Palma")).map(IrishtuneSearchPage.Row::code).contains("Drv+4");
    }

    @Test
    void an_album_that_is_not_listed_is_unknown() throws IOException {
        assertThat(dervish().find("Dervish", "Spirit")).isEmpty();
        assertThat(dervish().find("Altan", "Live in Palma")).isEmpty();
        assertThat(dervish().find("Dervish", "")).isEmpty();
        assertThat(dervish().find(null, null)).isEmpty();
    }

    @Test
    void several_rows_for_the_same_artist_and_title_are_unknown() {
        var page = new IrishtuneSearchPage(java.util.List.of(
                new IrishtuneSearchPage.Row("A+1", 1990, "Dervish", "Live", ""),
                new IrishtuneSearchPage.Row("A+2", 1995, "Dervish", "Live", "")));

        assertThat(page.find("Dervish", "Live")).isEmpty();
    }

    @Test
    void a_longer_artist_is_searched_by_its_first_fifteen_characters_and_filtered_on_the_full_name() {
        assertThat(IrishtuneSearchPage.searchValue("Dervish")).isEqualTo("Dervish");
        assertThat(IrishtuneSearchPage.searchValue("  Planxty  ")).isEqualTo("Planxty");
        assertThat(IrishtuneSearchPage.searchValue("The Bothy Band of Ireland")).isEqualTo("The Bothy Band");
        assertThat(IrishtuneSearchPage.searchValue("The Bothy Band of Ireland")).hasSizeLessThanOrEqualTo(15);

        var page = new IrishtuneSearchPage(java.util.List.of(
                new IrishtuneSearchPage.Row("B+1", 1976, "The Bothy Band of Ireland", "Out of the Wind", ""),
                new IrishtuneSearchPage.Row("B+2", 1975, "The Bothy Band", "Out of the Wind", "")));
        assertThat(page.find("The Bothy Band of Ireland", "Out of the Wind")).map(IrishtuneSearchPage.Row::code).contains("B+1");
    }

    @Test
    void a_page_that_is_not_a_results_page_is_unknown() throws IOException {
        assertThat(IrishtuneSearchPage.parse("<html><body><p>Down for maintenance</p></body></html>")).isEmpty();
        assertThat(IrishtuneSearchPage.parse(IrishtuneAlbumPageTest.fixture("album-drv3.html"))).isEmpty();
        assertThat(IrishtuneSearchPage.parse(null)).isEmpty();
    }

    @Test
    void a_results_page_without_albums_has_no_rows() {
        var html = "<h2>Album Search Results <img alt=\"cd\"></h2><ul><li><b>0</b> albums match your search.</li></ul>";

        assertThat(IrishtuneSearchPage.parse(html).orElseThrow().rows()).isEmpty();
    }

    @Test
    void a_row_that_is_not_as_expected_makes_the_page_unknown() throws IOException {
        var html = IrishtuneAlbumPageTest.fixture("search-dervish.html").replace("<td>1996</td>", "<td>sometime</td>");

        assertThat(IrishtuneSearchPage.parse(html)).isEmpty();
    }
}
