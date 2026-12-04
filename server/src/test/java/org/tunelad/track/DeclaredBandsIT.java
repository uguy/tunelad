package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.ClassifyArtist;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's requirement "Declared Bands can be found by normalised name". */
class DeclaredBandsIT extends AbstractApiTest {

    @Autowired
    ArtistService artistService;

    private void putJson(String uri, Object body, Object... vars) {
        client.put().uri(uri, vars).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isOk();
    }

    /** A Band whose kind (and members) an Account set. */
    private ArtistDTO declaredBand(String name, String... members) {
        var artist = artistService.execute(new ClassifyArtist(name, null, null, "thesession", Set.of())).block();
        putJson("/api/artists/{id}", Map.of("kind", "band"), artist.id());
        if (members.length > 0) {
            putJson("/api/artists/{id}/members", Map.of("members", List.of(members)), artist.id());
        }
        return artist;
    }

    @Test
    void found_ignoring_a_leading_the() {
        var band = declaredBand("The Bothy Band", "Matt Molloy", "Paddy Keenan");

        var found = artistService.findDeclaredBands("Bothy Band").collectList().block();

        assertThat(found).hasSize(1);
        assertThat(found.get(0).id()).isEqualTo(band.id());
        assertThat(found.get(0).members()).extracting(ArtistDTO.Ref::name).containsExactly("Matt Molloy", "Paddy Keenan");
    }

    @Test
    void found_ignoring_case_whitespace_and_punctuation() {
        declaredBand("The Bothy  Band!", "Matt Molloy");

        assertThat(artistService.findDeclaredBands("  bothy band ").collectList().block()).hasSize(1);
        assertThat(artistService.findDeclaredBands("the BOTHY band.").collectList().block()).hasSize(1);
        assertThat(artistService.findDeclaredBands("Bothy").collectList().block()).isEmpty();
    }

    @Test
    void a_declared_band_without_members_is_answered_empty_handed() {
        declaredBand("Dervish");

        var found = artistService.findDeclaredBands("dervish").collectList().block();

        assertThat(found).hasSize(1);
        assertThat(found.get(0).members()).isEmpty();
    }

    @Test
    void a_found_band_is_not_declared() {
        artistService.execute(new ClassifyArtist("The Bothy Band", ArtistKind.BAND, List.of("Matt Molloy"), "thesession", Set.of())).block();

        assertThat(artistService.findDeclaredBands("Bothy Band").collectList().block()).isEmpty();
    }

    @Test
    void a_musician_or_unclassified_artist_is_not_a_band() {
        var musician = artistService.execute(new ClassifyArtist("Bothy Band", null, null, "thesession", Set.of())).block();
        putJson("/api/artists/{id}", Map.of("kind", "musician"), musician.id());
        artistService.execute(new ClassifyArtist("The Bothy Band", null, null, "thesession", Set.of())).block();

        assertThat(artistService.findDeclaredBands("Bothy Band").collectList().block()).isEmpty();
    }

    @Test
    void a_blank_name_finds_nothing() {
        declaredBand("The Bothy Band");

        assertThat(artistService.findDeclaredBands("  ").collectList().block()).isEmpty();
        assertThat(artistService.findDeclaredBands("!!").collectList().block()).isEmpty();
        assertThat(artistService.findDeclaredBands(null).collectList().block()).isEmpty();
    }
}
