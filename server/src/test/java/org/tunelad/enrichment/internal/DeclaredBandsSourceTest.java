package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.ArtistService;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The enrichment spec's "Bands are discovered from declared Bands first", as the source answers it. */
class DeclaredBandsSourceTest {

    private final ArtistService artistService = mock(ArtistService.class);

    private final DeclaredBandsSource source = new DeclaredBandsSource(artistService);

    private static ArtistDTO band(String name, String... members) {
        return new ArtistDTO(name, name, ArtistKind.BAND, "declared",
                java.util.Arrays.stream(members).map(member -> new ArtistDTO.Ref(member, member, null, null)).toList(), List.of(),
                null, null, List.of(), null, null, null, java.util.Map.of(), 0, 0, 0);
    }

    @Test
    void answers_a_band_and_its_member_names() {
        when(artistService.findDeclaredBands("bothy band")).thenReturn(Flux.just(band("The Bothy Band", "Matt Molloy", "Paddy Keenan")));

        var finding = source.findArtist("bothy band").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.members()).containsExactly("Matt Molloy", "Paddy Keenan");
    }

    @Test
    void a_declared_band_without_members_answers_nothing() {
        when(artistService.findDeclaredBands("Dervish")).thenReturn(Flux.just(band("Dervish")));

        assertThat(source.findArtist("Dervish").block()).isNull();
    }

    @Test
    void the_first_band_with_members_answers() {
        when(artistService.findDeclaredBands("Bothy")).thenReturn(Flux.just(band("A Bothy"), band("The Bothy", "Matt Molloy"), band("Bothy!", "Other")));

        assertThat(source.findArtist("Bothy").block().members()).containsExactly("Matt Molloy");
    }

    @Test
    void no_band_answers_nothing_and_it_knows_no_album() {
        when(artistService.findDeclaredBands("Nobody")).thenReturn(Flux.empty());

        assertThat(source.findArtist("Nobody").block()).isNull();
        assertThat(source.findAlbum("Nobody", "Anything").block()).isNull();
        assertThat(source.id()).isEqualTo("declared-bands");
    }
}
