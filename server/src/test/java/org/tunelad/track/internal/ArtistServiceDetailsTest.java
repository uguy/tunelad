package org.tunelad.track.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.CoverStore;
import org.tunelad.track.ArtistKind;
import org.tunelad.tune.TuneCatalog;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The validation of the details and of the membership years of an Artist: no database, no Spring. */
class ArtistServiceDetailsTest {

    private final Artists artists = mock(Artists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final DefaultArtistService service = new DefaultArtistService(artists, events, mock(CoverStore.class), mock(Albums.class),
            mock(Tracks.class), mock(TrackMapper.class), mock(AlbumMapper.class), mock(TuneCatalog.class));

    @BeforeEach
    void artistsExist() {
        when(artists.find("mm")).thenReturn(Mono.just(new Artist("mm", "Michael McGoldrick", null)));
        when(artists.find("lunasa")).thenReturn(Mono.just(new Artist("lunasa", "Lúnasa", ArtistKind.BAND)));
        when(artists.setDetails(anyString(), any())).thenReturn(Mono.empty());
        when(artists.instruments(anyString())).thenReturn(Flux.empty());
        when(artists.counts(anyString())).thenReturn(Mono.just(new ArtistCounts(0, 0, 0)));
        when(artists.memberships(anyString())).thenReturn(Flux.empty());
        when(events.publish(any())).thenReturn(Mono.empty());
    }

    private void refused(Mono<?> call) {
        StepVerifier.create(call).expectError(BadRequestException.class).verify();
        verify(artists, never()).setDetails(anyString(), any());
        verify(artists, never()).replaceMembers(anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "ftp://example.org", "not a url"})
    void a_website_that_is_not_http_or_https_is_refused(String website) {
        refused(service.setDetails("mm", null, null, null, null, website));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.org/mm", "http://example.org"})
    void an_http_or_https_website_is_stored(String website) {
        StepVerifier.create(service.setDetails("mm", null, null, null, null, website)).expectNextCount(1).verifyComplete();

        var stored = ArgumentCaptor.forClass(ArtistDetails.class);
        verify(artists).setDetails(org.mockito.ArgumentMatchers.eq("mm"), stored.capture());
        assertThat(stored.getValue().website()).isEqualTo(website);
    }

    @ParameterizedTest
    @ValueSource(ints = {90, 999, 3000})
    void a_year_out_of_range_is_refused(int year) {
        refused(service.setDetails("mm", null, year, null, null, null));
    }

    @Test
    void instruments_are_unique_ignoring_case_and_blanks() {
        StepVerifier.create(service.setDetails("mm", " Manchester ", 1990, List.of("Flute", "flute", " FLUTE ", "whistle", " "), "  ", null))
                .expectNextCount(1).verifyComplete();

        var stored = ArgumentCaptor.forClass(ArtistDetails.class);
        verify(artists).setDetails(org.mockito.ArgumentMatchers.eq("mm"), stored.capture());
        assertThat(stored.getValue()).isEqualTo(new ArtistDetails("Manchester", 1990, List.of("Flute", "whistle"), null, null));
    }

    @Test
    void a_membership_cannot_end_before_it_starts() {
        refused(service.replaceMembers("lunasa", List.of(new DefaultArtistService.MemberInput("Michael McGoldrick", 2008, 2003))));
    }

    @Test
    void a_membership_year_must_be_a_year() {
        refused(service.replaceMembers("lunasa", List.of(new DefaultArtistService.MemberInput("Michael McGoldrick", 20, null))));
    }

    @Test
    void a_band_cannot_be_its_own_member() {
        refused(service.replaceMembers("lunasa", List.of(new DefaultArtistService.MemberInput(" lúnasa ", null, null))));
    }
}
