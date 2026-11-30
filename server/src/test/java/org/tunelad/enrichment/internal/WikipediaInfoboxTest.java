package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.ArtistKind;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** The strict infobox reading, on wikitext shaped like the leads of Wikipedia articles. */
class WikipediaInfoboxTest {

    @Test
    void a_group_has_its_members_without_links_notes_or_dates() {
        var finding = WikipediaInfobox.artist("""
                {{Infobox musical artist
                | background = group_or_band
                | current_members =
                * [[Matt Molloy]]<ref name="x">Since 1975</ref>
                * [[Paddy Moloney|Paddy]] (1962–2021)<br>[[Sean Potts]]
                | past_members = {{plainlist|* [[Michael Tubridy]]|* Peadar Mercier}}
                }}
                """);

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.members()).containsExactly("Matt Molloy", "Paddy", "Sean Potts", "Michael Tubridy", "Peadar Mercier");
    }

    @Test
    void a_group_without_members_is_still_a_band() {
        var finding = WikipediaInfobox.artist("{{Infobox musical artist\n| background = group_or_band\n}}");

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.members()).isEmpty();
    }

    @Test
    void an_unclear_background_is_unknown() {
        assertThat(WikipediaInfobox.artist("{{Infobox musical artist\n| background = temporary\n}}")).isNull();
        assertThat(WikipediaInfobox.artist("{{Infobox musical artist\n| name = X\n}}")).isNull();
        assertThat(WikipediaInfobox.artist("{{Infobox person\n| background = group_or_band\n}}")).isNull();
        assertThat(WikipediaInfobox.artist("no infobox")).isNull();
        assertThat(WikipediaInfobox.artist("{{Infobox musical artist\n| background = group_or_band\n")).isNull();
    }

    @Test
    void release_dates_are_complete_or_unknown() {
        assertThat(WikipediaInfobox.releaseDate("{{Start date|1999|5|1}}")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.releaseDate("{{start date|df=y|1999|05|01}}<ref>x</ref>")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.releaseDate("1 May 1999")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.releaseDate("May 1, 1999")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.releaseDate("1999-05-01")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.releaseDate("{{Start date|1999|5}}")).isNull();
        assertThat(WikipediaInfobox.releaseDate("May 1999")).isNull();
        assertThat(WikipediaInfobox.releaseDate("1999")).isNull();
        assertThat(WikipediaInfobox.releaseDate("{{Start date|1999|2|31}}")).isNull();
        assertThat(WikipediaInfobox.releaseDate(null)).isNull();
    }

    @Test
    void an_album_has_its_artist_date_and_cover() {
        var album = WikipediaInfobox.album("{{Infobox album\n| artist = [[Dervish (band)|Dervish]]\n| cover = File:A b.jpg\n"
                + "| released = {{Start date|1999|5|1}}\n}}");

        assertThat(album.artist()).isEqualTo("Dervish");
        assertThat(album.cover()).isEqualTo("A b.jpg");
        assertThat(album.releaseDate()).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(WikipediaInfobox.album("{{Infobox album\n| artist = X\n| cover =\n}}").cover()).isNull();
        assertThat(WikipediaInfobox.album("{{Infobox musical artist\n| background = group_or_band\n}}")).isNull();
    }

    @Test
    void names_are_compared_ignoring_case_punctuation_a_leading_the_and_a_parenthetical() {
        assertThat(WikipediaInfobox.normalize("The Bothy Band")).isEqualTo(WikipediaInfobox.normalize("bothy  band"));
        assertThat(WikipediaInfobox.normalize("Dervish (band)")).isEqualTo(WikipediaInfobox.normalize("Dervish"));
        assertThat(WikipediaInfobox.normalize("Planxty")).isNotEqualTo(WikipediaInfobox.normalize("Planxty Live"));
    }
}
