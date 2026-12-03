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

    @Test
    void an_artist_has_its_origin_active_since_year_instruments_website_and_image() {
        var wikitext = """
                {{Infobox musical artist
                | image = [[File:Michael McGoldrick.jpg|200px]]
                | origin = [[Manchester]], England
                | years_active = {{nowrap|1990–present}}
                | background = solo_singer
                | instrument = [[Flute]], [[uilleann pipes]]<ref>x</ref>
                | website = {{Official website|https://www.michaelmcgoldrick.com}}
                }}
                """;
        var finding = WikipediaInfobox.artist(wikitext);

        assertThat(finding.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(finding.origin()).isEqualTo("Manchester, England");
        assertThat(finding.activeSince()).isEqualTo(1990);
        assertThat(finding.instruments()).containsExactly("flute", "uilleann pipes");
        assertThat(finding.website()).isEqualTo(java.net.URI.create("https://www.michaelmcgoldrick.com"));
        // The image is a file name only when it is a plain one
        assertThat(WikipediaInfobox.artistImage(wikitext)).isNull();
        assertThat(WikipediaInfobox.artistImage("{{Infobox musical artist\n| image = Dervish band.jpg\n}}")).isEqualTo("Dervish band.jpg");
        assertThat(WikipediaInfobox.artistImage("{{Infobox musical artist\n| image = File:Dervish band.jpg\n}}")).isEqualTo("Dervish band.jpg");
        assertThat(WikipediaInfobox.artistImage("{{Infobox musical artist\n| image =\n}}")).isNull();
        assertThat(WikipediaInfobox.artistImage("no infobox")).isNull();
    }

    @Test
    void details_the_infobox_does_not_give_clearly_are_unknown() {
        var finding = WikipediaInfobox.artist("""
                {{Infobox musical artist
                | background = group_or_band
                | years_active = Late 1980s
                | website = {{URL|one.example}} and {{URL|two.example}}
                | origin =
                }}
                """);

        assertThat(finding.activeSince()).isNull();
        assertThat(finding.website()).isNull();
        assertThat(finding.origin()).isNull();
        assertThat(finding.instruments()).isEmpty();
    }

    @Test
    void active_since_is_the_first_year_when_the_value_starts_with_one() {
        assertThat(WikipediaInfobox.activeSince("1987–present")).isEqualTo(1987);
        assertThat(WikipediaInfobox.activeSince("{{nowrap|1987–2004}}, 2010–present")).isEqualTo(1987);
        assertThat(WikipediaInfobox.activeSince("[[1987 in music|1987]]–present")).isEqualTo(1987);
        assertThat(WikipediaInfobox.activeSince("circa 1987")).isNull();
        assertThat(WikipediaInfobox.activeSince("")).isNull();
        assertThat(WikipediaInfobox.activeSince(null)).isNull();
    }

    @Test
    void a_website_is_one_url_given_by_a_template_or_a_link() {
        assertThat(WikipediaInfobox.website("{{URL|altan.ie}}")).isEqualTo(java.net.URI.create("https://altan.ie"));
        assertThat(WikipediaInfobox.website("{{URL|1=http://altan.ie/index}}")).isEqualTo(java.net.URI.create("http://altan.ie/index"));
        assertThat(WikipediaInfobox.website("[https://altan.ie Official site]")).isEqualTo(java.net.URI.create("https://altan.ie"));
        assertThat(WikipediaInfobox.website("{{URL|not a host}}")).isNull();
        assertThat(WikipediaInfobox.website("altan.ie")).isNull();
        assertThat(WikipediaInfobox.website(null)).isNull();
    }

    @Test
    void a_track_listing_gives_its_titles_in_order() {
        var titles = WikipediaInfobox.trackListing("""
                Intro text
                {{Track listing
                | headline = Disc
                | title1 = [[Cooley's Reel|Cooley's]] / The Kesh
                | length1 = 3:20
                | title2 = Wassalou River<ref>Note</ref>
                | note2 = Instrumental<!-- hidden -->
                | total_length = 7:00
                }}
                """);

        assertThat(titles).containsExactly("Cooley's / The Kesh", "Wassalou River");
    }

    @Test
    void a_track_listing_that_is_not_the_expected_layout_is_unknown() {
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| title1 = A\n| title3 = C\n}}")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| title1 = A\n| title2 =\n}}")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| title1 = {{nowrap|A}}\n}}")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| title1 = A\n}}\n{{Track listing\n| title1 = B\n}}")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| length1 = 1:00\n}}")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("{{Track listing\n| title1 = A\n")).isEmpty();
        assertThat(WikipediaInfobox.trackListing("no listing")).isEmpty();
        assertThat(WikipediaInfobox.trackListing(null)).isEmpty();
    }
}
