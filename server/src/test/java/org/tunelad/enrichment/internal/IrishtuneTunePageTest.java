package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.tune.DanceType;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/** The strict tune page reading and the rhythm abbreviations. */
class IrishtuneTunePageTest {

    @Test
    void a_tune_page_gives_its_mode_and_the_usual_key() throws IOException {
        var page = IrishtuneTunePage.parse(IrishtuneAlbumPageTest.fixture("tune-1701.html")).orElseThrow();

        assertThat(page.mode()).isEqualTo("E Dorian");
        assertThat(page.key()).isEqualTo("Edorian");
    }

    @Test
    void modes_are_mapped_to_the_notation_of_the_usual_key() {
        assertThat(IrishtuneTunePage.key("G Major")).contains("Gmajor");
        assertThat(IrishtuneTunePage.key("A Minor")).contains("Aminor");
        assertThat(IrishtuneTunePage.key("D Mixolydian")).contains("Dmixolydian");
        assertThat(IrishtuneTunePage.key("F# Minor")).contains("F#minor");
        assertThat(IrishtuneTunePage.key("B♭ Major")).contains("Bbmajor");
    }

    @Test
    void a_mode_that_is_not_a_key_is_unknown() {
        assertThat(IrishtuneTunePage.key("E Aeolian")).isEmpty();
        assertThat(IrishtuneTunePage.key("modal")).isEmpty();
        assertThat(IrishtuneTunePage.key("")).isEmpty();
        assertThat(IrishtuneTunePage.key(null)).isEmpty();
    }

    @Test
    void a_page_without_a_mode_is_unknown() throws IOException {
        var withoutKey = IrishtuneAlbumPageTest.fixture("tune-1701.html").replace("<td>E Dorian</td>", "<td></td>");

        assertThat(IrishtuneTunePage.parse(withoutKey)).isEmpty();
        assertThat(IrishtuneTunePage.parse(IrishtuneAlbumPageTest.fixture("album-drv3.html"))).isEmpty();
        assertThat(IrishtuneTunePage.parse("<p>Not found</p>")).isEmpty();
        assertThat(IrishtuneTunePage.parse(null)).isEmpty();
    }

    @Test
    void known_rhythm_abbreviations_are_dance_types() {
        assertThat(IrishtuneTunePage.danceType("Reel")).contains(DanceType.REEL);
        assertThat(IrishtuneTunePage.danceType("JigD")).contains(DanceType.JIG);
        assertThat(IrishtuneTunePage.danceType("JigSl")).contains(DanceType.SLIP_JIG);
        assertThat(IrishtuneTunePage.danceType("Hpipe")).contains(DanceType.HORNPIPE);
        assertThat(IrishtuneTunePage.danceType("Mzrka")).contains(DanceType.MAZURKA);
        assertThat(IrishtuneTunePage.danceType(" waltz ")).contains(DanceType.WALTZ);
    }

    @Test
    void an_abbreviation_without_a_dance_type_is_unknown() {
        assertThat(IrishtuneTunePage.danceType("Air")).isEmpty();
        assertThat(IrishtuneTunePage.danceType("Song")).isEmpty();
        assertThat(IrishtuneTunePage.danceType("SgJig")).isEmpty();
        assertThat(IrishtuneTunePage.danceType(null)).isEmpty();
    }
}
