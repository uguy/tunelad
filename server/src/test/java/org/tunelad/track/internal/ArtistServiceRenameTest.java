package org.tunelad.track.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.media.CoverStore;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.event.ArtistChanged;
import org.tunelad.tune.TuneCatalog;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The rules of renaming an Artist: no database, no Spring. */
class ArtistServiceRenameTest {

    private final Artists artists = mock(Artists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final DefaultArtistService service = new DefaultArtistService(artists, events, mock(CoverStore.class), mock(Albums.class),
            mock(Tracks.class), mock(TrackMapper.class), mock(AlbumMapper.class), mock(TuneCatalog.class));

    /** What the store holds: the name is what the last rename wrote. */
    private String stored = "Lunasa";

    @BeforeEach
    void anArtistExists() {
        when(artists.find("lunasa")).thenAnswer(call -> Mono.just(new Artist("lunasa", stored, ArtistKind.BAND)));
        when(artists.find("altan")).thenReturn(Mono.just(new Artist("altan", "Altan", ArtistKind.BAND)));
        when(artists.findByName(anyString())).thenReturn(Mono.empty());
        when(artists.findByName("Altan")).thenReturn(Mono.just(new Artist("altan", "Altan", ArtistKind.BAND)));
        when(artists.rename(anyString(), anyString())).thenAnswer(call -> {
            stored = call.getArgument(1);
            return Mono.empty();
        });
        when(artists.memberships(anyString())).thenReturn(Flux.empty());
        when(artists.instruments(anyString())).thenReturn(Flux.empty());
        when(artists.counts(anyString())).thenReturn(Mono.just(new ArtistCounts(0, 0, 0)));
        when(events.publish(any())).thenReturn(Mono.empty());
    }

    private void refused(Mono<?> call, Class<? extends Throwable> error) {
        StepVerifier.create(call).expectError(error).verify();
        verify(artists, never()).rename(anyString(), anyString());
        verify(events, never()).publish(any());
    }

    private void conflicts(Mono<?> call) {
        StepVerifier.create(call)
                .expectErrorSatisfies(e -> assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
                        status -> assertThat(status.getStatusCode()).isEqualTo(HttpStatus.CONFLICT)))
                .verify();
        verify(events, never()).publish(any());
    }

    @Test
    void a_rename_is_stored_trimmed_and_announced_as_an_accounts() {
        StepVerifier.create(service.rename("lunasa", "  Lúnasa "))
                .assertNext(artist -> assertThat(artist.name()).isEqualTo("Lúnasa"))
                .verifyComplete();

        verify(artists).rename("lunasa", "Lúnasa");
        var published = ArgumentCaptor.forClass(Object.class);
        verify(events).publish(published.capture());
        assertThat(published.getValue()).isInstanceOfSatisfying(ArtistChanged.class, changed -> {
            assertThat(changed.origin()).isEqualTo(Origin.ACCOUNT);
            assertThat(changed.artist().name()).isEqualTo("Lúnasa");
        });
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t"})
    void a_blank_name_is_refused(String name) {
        refused(service.rename("lunasa", name), BadRequestException.class);
    }

    @Test
    void a_name_longer_than_the_limit_is_refused() {
        refused(service.rename("lunasa", "x".repeat(DefaultArtistService.MAX_NAME + 1)), BadRequestException.class);
    }

    @Test
    void a_name_at_the_limit_is_stored() {
        var name = "x".repeat(DefaultArtistService.MAX_NAME);

        StepVerifier.create(service.rename("lunasa", name)).expectNextCount(1).verifyComplete();

        verify(artists).rename("lunasa", name);
    }

    @Test
    void another_artists_name_conflicts() {
        conflicts(service.rename("lunasa", "Altan"));

        verify(artists, never()).rename(anyString(), anyString());
    }

    @Test
    void its_own_name_in_another_case_is_allowed() {
        when(artists.findByName("LUNASA")).thenReturn(Mono.just(new Artist("lunasa", "Lunasa", ArtistKind.BAND)));

        StepVerifier.create(service.rename("lunasa", " LUNASA "))
                .assertNext(artist -> assertThat(artist.name()).isEqualTo("LUNASA"))
                .verifyComplete();

        verify(artists).rename("lunasa", "LUNASA");
    }

    @Test
    void its_own_name_unchanged_is_allowed() {
        when(artists.findByName("Lunasa")).thenReturn(Mono.just(new Artist("lunasa", "Lunasa", ArtistKind.BAND)));

        StepVerifier.create(service.rename("lunasa", "Lunasa")).expectNextCount(1).verifyComplete();

        verify(artists).rename("lunasa", "Lunasa");
    }

    @Test
    void a_name_taken_meanwhile_conflicts() {
        when(artists.rename("lunasa", "Dervish")).thenReturn(Mono.error(new DuplicateKeyException("track_artists_name_idx")));

        conflicts(service.rename("lunasa", "Dervish"));
    }

    @Test
    void an_unknown_artist_is_not_found() {
        when(artists.find("nobody")).thenReturn(Mono.empty());

        refused(service.rename("nobody", "Lúnasa"), NotFoundException.class);
    }
}
