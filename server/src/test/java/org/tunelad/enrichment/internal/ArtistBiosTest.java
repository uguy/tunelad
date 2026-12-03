package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The words of a short bio: the cut of an extract and the sentences generated from the details ("A bio is generated when none is found"). */
class ArtistBiosTest {

    private static ArtistDTO artist(String name, ArtistKind kind, String origin, Integer since, List<String> instruments,
                                    List<ArtistDTO.Ref> members, List<ArtistDTO.Ref> bands) {
        return new ArtistDTO("a1", name, kind, kind == null ? null : "declared", members, bands, origin, since, instruments, null, null,
                null, Map.of(), 0, 0, 0);
    }

    @Test
    void generated_from_the_details() {
        var michael = artist("Michael McGoldrick", ArtistKind.MUSICIAN, "Manchester, England", 1990,
                List.of("flute", "uilleann pipes"), List.of(), List.of());

        assertThat(ArtistBios.generate(michael))
                .contains("Michael McGoldrick is a flute and uilleann pipes player from Manchester, England, active since 1990.");
    }

    @Test
    void a_band_names_its_members() {
        var altan = artist("Altan", ArtistKind.BAND, "Donegal", 1987, List.of(),
                List.of(new ArtistDTO.Ref("m1", "Mairéad Ní Mhaonaigh", null, null), new ArtistDTO.Ref("m2", "Paul Brock", null, null)), List.of());

        assertThat(ArtistBios.generate(altan))
                .contains("Altan is a band from Donegal, active since 1987. Its members include Mairéad Ní Mhaonaigh and Paul Brock.");
    }

    @Test
    void a_musician_names_its_bands() {
        var paul = artist("Paul Brock", ArtistKind.MUSICIAN, null, null, List.of("accordion"), List.of(),
                List.of(new ArtistDTO.Ref("b1", "Altan", null, null)));

        assertThat(ArtistBios.generate(paul)).contains("Paul Brock is an accordion player. Paul Brock has played with Altan.");
    }

    @Test
    void nothing_known_gives_no_bio() {
        assertThat(ArtistBios.generate(artist("Nobody", null, null, null, List.of(), List.of(), List.of()))).isEmpty();
    }

    @Test
    void a_short_extract_is_kept_whole() {
        assertThat(ArtistBios.shorten("Dervish are an Irish folk band.\n\nFormed in Sligo.")).contains("Dervish are an Irish folk band. Formed in Sligo.");
    }

    @Test
    void a_long_extract_is_cut_at_the_end_of_a_sentence_within_400_characters() {
        var sentence = "Dervish are an Irish folk band from Sligo that formed in 1989. ";
        var cut = ArtistBios.shorten(sentence.repeat(10)).orElseThrow();

        assertThat(cut.length()).isLessThanOrEqualTo(ArtistBios.MAX);
        assertThat(cut).endsWith("in 1989.");
        assertThat(cut).isEqualTo((sentence.repeat(6)).strip());
    }

    @Test
    void a_first_sentence_longer_than_the_limit_is_no_extract() {
        assertThat(ArtistBios.shorten("word ".repeat(100) + "end.")).isEmpty();
        assertThat(ArtistBios.shorten("  ")).isEmpty();
    }
}
