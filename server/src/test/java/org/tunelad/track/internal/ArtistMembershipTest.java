package org.tunelad.track.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.TransactionalEvents;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.event.ArtistChanged;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The rules of Band membership and of kinds: no database, no Spring. */
class ArtistMembershipTest {

    private final Artists artists = mock(Artists.class);
    private final TransactionalEvents events = mock(TransactionalEvents.class);
    private final ArtistMembership service = new ArtistMembership(artists, new ArtistViews(artists, events));

    /** The Artists stored, by id; an Artist named for the first time is added unclassified. */
    private final Map<String, Artist> stored = new HashMap<>();

    /** The Bands of Michael McGoldrick before the call. */
    private final List<Membership> before = new ArrayList<>();

    private void store(String id, String name, ArtistKind kind) {
        stored.put(id, new Artist(id, name, kind));
    }

    private static String idOf(String name) {
        return name.strip().toLowerCase(Locale.ROOT).replace(" ", "");
    }

    @BeforeEach
    void artistsExist() {
        store("michaelmcgoldrick", "Michael McGoldrick", ArtistKind.MUSICIAN);
        store("lúnasa", "Lúnasa", ArtistKind.BAND);
        store("flook", "Flook", ArtistKind.BAND);
        store("capercaillie", "Capercaillie", ArtistKind.BAND);
        store("altan", "Altan", ArtistKind.BAND);
        store("kevincrawford", "Kevin Crawford", ArtistKind.MUSICIAN);
        when(artists.find(anyString())).thenAnswer(call -> Mono.justOrEmpty(stored.get(call.<String>getArgument(0))));
        when(artists.findOrCreate(anyString())).thenAnswer(call -> {
            var name = call.<String>getArgument(0).strip();
            return Mono.just(stored.computeIfAbsent(idOf(name), id -> new Artist(id, name, null)));
        });
        when(artists.findAllById(any())).thenAnswer(call -> Flux.fromIterable(call.<Collection<String>>getArgument(0)).map(stored::get));
        when(artists.bandMemberships("michaelmcgoldrick")).thenAnswer(call -> Flux.fromIterable(before));
        when(artists.replaceBands(anyString(), any())).thenReturn(Mono.empty());
        when(artists.memberships(anyString())).thenReturn(Flux.empty());
        when(artists.instruments(anyString())).thenReturn(Flux.empty());
        when(artists.counts(anyString())).thenReturn(Mono.just(new ArtistCounts(0, 0, 0)));
        when(events.publish(any())).thenReturn(Mono.empty());
    }

    private static ArtistMembership.BandInput band(String name, Integer from, Integer until) {
        return new ArtistMembership.BandInput(name, from, until);
    }

    private static Artists.Member member(String id, Integer from, Integer until) {
        return new Artists.Member(id, from, until);
    }

    private void was(String id, Integer from, Integer until) {
        before.add(new Membership(stored.get(id), from, until));
    }

    private List<ArtistChanged> announced() {
        var published = ArgumentCaptor.forClass(Object.class);
        verify(events, atLeast(0)).publish(published.capture());
        return published.getAllValues().stream().map(ArtistChanged.class::cast).toList();
    }

    private void refused(Mono<?> call, Class<? extends Throwable> error) {
        StepVerifier.create(call).expectError(error).verify();
        verify(artists, never()).replaceBands(anyString(), any());
        verify(events, never()).publish(any());
    }

    private void conflicts(Mono<?> call) {
        StepVerifier.create(call)
                .expectErrorSatisfies(e -> assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
                        status -> assertThat(status.getStatusCode()).isEqualTo(HttpStatus.CONFLICT)))
                .verify();
        verify(artists, never()).replaceBands(anyString(), any());
        verify(events, never()).publish(any());
    }

    @Test
    void the_bands_are_replaced_and_the_musician_and_each_band_whose_members_changed_announced_once() {
        was("lúnasa", 2003, 2008);
        was("flook", null, null);
        was("capercaillie", 1990, null);

        StepVerifier.create(service.replaceBands("michaelmcgoldrick", List.of(
                        band("Lúnasa", 2003, 2008), band("Capercaillie", 1991, null), band(" Moving Hearts ", null, null))))
                .assertNext(artist -> assertThat(artist.id()).isEqualTo("michaelmcgoldrick"))
                .verifyComplete();

        verify(artists).replaceBands("michaelmcgoldrick", List.of(
                member("lúnasa", 2003, 2008), member("capercaillie", 1991, null), member("movinghearts", null, null)));
        var changes = announced();
        assertThat(changes).allSatisfy(changed -> assertThat(changed.origin()).isEqualTo(Origin.ACCOUNT));
        // Lúnasa keeps the same membership: its members did not change
        assertThat(changes).extracting(ArtistChanged::artistId)
                .containsExactly("michaelmcgoldrick", "capercaillie", "movinghearts", "flook");
    }

    @Test
    void a_new_band_is_created_by_name_and_announced_only_with_its_members() {
        StepVerifier.create(service.replaceBands("michaelmcgoldrick", List.of(band("Moving Hearts", 1981, 1985))))
                .expectNextCount(1).verifyComplete();

        verify(artists).findOrCreate("Moving Hearts");
        verify(artists, never()).findOrCreateReported(anyString());
        assertThat(announced()).extracting(ArtistChanged::artistId).containsExactly("michaelmcgoldrick", "movinghearts");
    }

    @Test
    void blank_names_are_ignored_and_repeats_count_once_ignoring_case() {
        StepVerifier.create(service.replaceBands("michaelmcgoldrick", Arrays.asList(
                        band(" lúnasa ", 2003, null), band("LÚNASA", 1999, null), band("  ", null, null), band(null, null, null), null)))
                .expectNextCount(1).verifyComplete();

        verify(artists).replaceBands("michaelmcgoldrick", List.of(member("lúnasa", 2003, null)));
    }

    @Test
    void an_empty_list_leaves_no_band_and_announces_the_bands_left() {
        was("lúnasa", 2003, 2008);

        StepVerifier.create(service.replaceBands("michaelmcgoldrick", List.of())).expectNextCount(1).verifyComplete();

        verify(artists).replaceBands("michaelmcgoldrick", List.of());
        assertThat(announced()).extracting(ArtistChanged::artistId).containsExactly("michaelmcgoldrick", "lúnasa");
    }

    @Test
    void an_unclassified_artist_may_get_bands() {
        store("michaelmcgoldrick", "Michael McGoldrick", null);

        StepVerifier.create(service.replaceBands("michaelmcgoldrick", List.of(band("Altan", null, null))))
                .expectNextCount(1).verifyComplete();

        verify(artists).replaceBands("michaelmcgoldrick", List.of(member("altan", null, null)));
    }

    @Test
    void a_band_has_no_bands() {
        conflicts(service.replaceBands("altan", List.of(band("Lúnasa", null, null))));
    }

    @Test
    void a_musician_cannot_be_named_as_a_band() {
        conflicts(service.replaceBands("michaelmcgoldrick", List.of(band("Lúnasa", null, null), band("Kevin Crawford", null, null))));
    }

    @Test
    void an_artist_cannot_be_its_own_band() {
        refused(service.replaceBands("michaelmcgoldrick", List.of(band(" michael mcgoldrick ", null, null))), BadRequestException.class);
    }

    @Test
    void a_membership_cannot_end_before_it_starts() {
        refused(service.replaceBands("michaelmcgoldrick", List.of(band("Lúnasa", 2008, 2003))), BadRequestException.class);
    }

    @Test
    void a_membership_year_must_be_a_year() {
        refused(service.replaceBands("michaelmcgoldrick", List.of(band("Lúnasa", 20, null))), BadRequestException.class);
    }

    @Test
    void an_unknown_artist_is_not_found() {
        refused(service.replaceBands("nobody", List.of(band("Lúnasa", null, null))), NotFoundException.class);
    }

    private void refusedMembers(String id, ArtistMembership.MemberInput input) {
        StepVerifier.create(service.replaceMembers(id, List.of(input))).expectError(BadRequestException.class).verify();
        verify(artists, never()).replaceMembers(anyString(), any());
    }

    @Test
    void a_members_years_cannot_end_before_they_start() {
        refusedMembers("lúnasa", new ArtistMembership.MemberInput("Michael McGoldrick", 2008, 2003));
    }

    @Test
    void a_members_year_must_be_a_year() {
        refusedMembers("lúnasa", new ArtistMembership.MemberInput("Michael McGoldrick", 20, null));
    }

    @Test
    void a_band_cannot_be_its_own_member() {
        refusedMembers("lúnasa", new ArtistMembership.MemberInput(" lúnasa ", null, null));
    }
}
