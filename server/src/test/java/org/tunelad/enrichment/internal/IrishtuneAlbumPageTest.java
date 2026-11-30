package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

/** The strict album page reading, on pages recorded from irishtune.info. */
class IrishtuneAlbumPageTest {

    static String fixture(String name) throws IOException {
        try (var in = IrishtuneAlbumPageTest.class.getResourceAsStream("/irishtune/" + name)) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    @Test
    void an_album_page_gives_its_year_cover_and_musicians_without_instruments() throws IOException {
        var page = IrishtuneAlbumPage.parse(fixture("album-drv3.html")).orElseThrow();

        assertThat(page.artist()).isEqualTo("Dervish");
        assertThat(page.title()).isEqualTo("At the End of the Day");
        assertThat(page.year()).isEqualTo(1996);
        assertThat(page.cover()).isEqualTo(URI.create("https://m.media-amazon.com/images/I/41M57Z1EQDL._SX1200_QL90_.jpg"));
        assertThat(page.musicians()).containsExactly("Cathy Jordan", "Shane Mc Aleer", "Liam Kelly", "Shane Mitchell",
                "Michael Holmes", "Brian McDonagh");
    }

    @Test
    void the_tunes_of_a_track_continue_on_the_rows_without_a_track_number() throws IOException {
        var page = IrishtuneAlbumPage.parse(fixture("album-drv3.html")).orElseThrow();

        var first = page.tracks().get(0);
        assertThat(first.label()).isEqualTo("1");
        assertThat(first.tunes()).containsExactly(
                new IrishtuneAlbumPage.Tune(1, "Reel", 1701, "Roscommon Reel"),
                new IrishtuneAlbumPage.Tune(2, "Reel", 3567, "Eddie Duffy's Favourite"),
                new IrishtuneAlbumPage.Tune(3, "Reel", 918, "Touching Cloth"));
        assertThat(page.tracks().get(1).tunes()).containsExactly(new IrishtuneAlbumPage.Tune(1, "Air", 2191, "Ar Éirinn ní Neosfainn Cé Hí"));
        var third = page.tracks().get(2);
        assertThat(third.label()).isEqualTo("3");
        assertThat(third.tunes()).extracting(IrishtuneAlbumPage.Tune::rhythm).startsWith("Mzrka", "Reel", "Reel");
    }

    @Test
    void a_second_album_page_is_read_the_same_way() throws IOException {
        var page = IrishtuneAlbumPage.parse(fixture("album-drv4.html")).orElseThrow();

        assertThat(page.title()).isEqualTo("Live in Palma");
        assertThat(page.year()).isEqualTo(1997);
        assertThat(page.cover()).isNotNull();
        assertThat(page.musicians()).hasSize(6).contains("Brian McDonagh", "Micheal Holmes");
        // A tune position may carry the time it starts at, as "1 (0:22)"
        assertThat(page.tracks().stream().flatMap(track -> track.tunes().stream()))
                .contains(new IrishtuneAlbumPage.Tune(1, "Song", 2327, "An Spailpín Fánach"));
        assertThat(page.tracks().get(0).label()).isEqualTo("1.1");
        assertThat(page.tracks().get(0).tunes().get(0)).isEqualTo(new IrishtuneAlbumPage.Tune(1, "JigSl", 500, "Dever the Dancer"));
    }

    @Test
    void musicians_are_split_at_the_commas_outside_the_parentheses() {
        assertThat(IrishtuneAlbumPage.musicians("A B (fiddle, viola), C D (flute),E F")).containsExactly("A B", "C D", "E F");
        assertThat(IrishtuneAlbumPage.musicians(null)).isEmpty();
    }

    @Test
    void the_year_falls_back_to_the_notes_without_the_json_ld() throws IOException {
        var html = fixture("album-drv3.html").replaceAll("(?s)<script type=\"application/ld\\+json\">.*?</script>", "");

        var page = IrishtuneAlbumPage.parse(html).orElseThrow();

        assertThat(page.year()).isEqualTo(1996);
        assertThat(page.cover()).isNull();
    }

    @Test
    void an_unrecognised_page_is_unknown() throws IOException {
        assertThat(IrishtuneAlbumPage.parse("<html><body><p>Not found</p></body></html>")).isEmpty();
        assertThat(IrishtuneAlbumPage.parse(fixture("tune-1701.html"))).isEmpty();
        assertThat(IrishtuneAlbumPage.parse("")).isEmpty();
        assertThat(IrishtuneAlbumPage.parse(null)).isEmpty();
    }

    @Test
    void a_track_row_that_is_not_as_expected_makes_the_page_unknown() throws IOException {
        var html = fixture("album-drv3.html").replace("href=\"/tune/1701/\"", "href=\"/somewhere/\"");

        assertThat(IrishtuneAlbumPage.parse(html)).isEmpty();
    }
}
