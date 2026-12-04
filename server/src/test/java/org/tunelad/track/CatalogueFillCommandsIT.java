package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.tunelad.track.command.AddCatalogueTrack.Listed;
import org.tunelad.track.command.AddCatalogueTracks;
import org.tunelad.track.command.AddCatalogueTracks.Entry;
import org.tunelad.track.command.AddCatalogueTracks.TunesFor;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillArtistPhoto;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The commands of enrichment on request: many Catalogue Tracks added idempotently (the unique place of an Album being the
 * last word), Tunes given to Catalogue Tracks that have none, and the Artist's new details filled under the {@code outranks}
 * rule (enrichment spec: "A found track list becomes Catalogue Tracks", "The Tunes of a found track", "Declared details kept").
 */
class CatalogueFillCommandsIT extends AlbumTestSupport {

    @org.springframework.beans.factory.annotation.Autowired
    ArtistService artistService;

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    private AddCatalogueTracks.Result add(AlbumDTO album, List<Entry> entries, List<TunesFor> tunes) {
        return trackService.execute(new AddCatalogueTracks(album.id(), entries, tunes, false, accountOf(UPLOADER_TOKEN))).block(Duration.ofSeconds(30));
    }

    private static Entry entry(int position, String title, Listed... tunes) {
        return new Entry(position, title, List.of(tunes));
    }

    @Test
    void missing_tracks_are_added_and_tracks_with_audio_stay() {
        var album = album("At the End of the Day", "Dervish");
        var first = alices("Wired", "Dervish", "At the End of the Day");
        var second = alices("Rock Palma", "Dervish", "At the End of the Day");

        var result = add(album, List.of(entry(1, "Wired"), entry(2, "Rock Palma"), entry(3, "Three"), entry(4, "Four"), entry(5, "Five")), List.of());

        assertThat(result.added()).extracting(TrackDTO::albumPosition).containsExactly(3, 4, 5);
        assertThat(result.added()).allMatch(track -> Boolean.TRUE.equals(track.catalogue()));
        var stored = getAlbum(album.id()).tracks();
        assertThat(stored).extracting(TrackDTO::title).containsExactlyInAnyOrder("Wired", "Rock Palma", "Three", "Four", "Five");
        assertThat(stored).extracting(TrackDTO::id).contains(first.id(), second.id());
        assertThat(getTrack(first.id()).title()).isEqualTo("Wired");
        assertThat(getTrack(first.id()).catalogue()).isFalse();
    }

    @Test
    void the_same_title_at_another_position_is_not_added() {
        var album = album("Arc", "Dervish");
        catalogue(album.id(), "Wassalou River", 2);

        var result = add(album, List.of(entry(3, "wassalou  RIVER!")), List.of());

        assertThat(result.added()).isEmpty();
        assertThat(getAlbum(album.id()).tracks()).hasSize(1);
    }

    @Test
    void a_taken_position_is_not_overwritten() {
        var album = album("Arc", "Dervish");
        var held = catalogue(album.id(), "Held", 1);

        var result = add(album, List.of(entry(1, "Other")), List.of());

        assertThat(result.added()).isEmpty();
        assertThat(getAlbum(album.id()).tracks()).extracting(TrackDTO::id).containsExactly(held.id());
    }

    @Test
    void running_again_adds_only_what_is_still_missing() {
        var album = album("Arc", "Dervish");
        var list = List.of(entry(1, "One"), entry(2, "Two"), entry(3, "Three"));
        assertThat(add(album, list, List.of()).added()).hasSize(3);

        assertThat(add(album, list, List.of()).added()).isEmpty();
        assertThat(add(album, List.of(entry(1, "One"), entry(2, "Two"), entry(3, "Three"), entry(4, "Four")), List.of()).added())
                .extracting(TrackDTO::title).containsExactly("Four");
        assertThat(count("track_tracks", "album_id = '" + album.id() + "'")).isEqualTo(4);
    }

    @Test
    void two_runs_at_once_leave_no_place_twice() {
        var album = album("Arc", "Dervish");
        var list = List.of(entry(1, "One"), entry(2, "Two"), entry(3, "Three"), entry(4, "Four"));
        var by = accountOf(UPLOADER_TOKEN);

        var results = reactor.core.publisher.Flux.merge(
                        trackService.execute(new AddCatalogueTracks(album.id(), list, List.of(), false, by)),
                        trackService.execute(new AddCatalogueTracks(album.id(), list, List.of(), false, by)))
                .collectList().block(Duration.ofSeconds(30));

        assertThat(results.stream().mapToInt(result -> result.added().size()).sum()).isEqualTo(4);
        assertThat(positions(album.id())).containsExactly(1, 2, 3, 4);
    }

    @Test
    void the_tunes_of_a_found_track_resolve_to_a_set_only_when_all_resolve() {
        var album = album("Arc", "Dervish");
        var cooleys = createTune("Cooley's", "reel");
        var kesh = createTune("The Kesh", "jig");

        var result = add(album, List.of(
                entry(1, "Cooley's / The Kesh", new Listed("Cooley's", cooleys), new Listed("The Kesh", kesh)),
                entry(2, "Cooley's / Unknown", new Listed("Cooley's", cooleys), new Listed("Unknown", null))), List.of());

        var one = result.added().get(0);
        assertThat(one.performances()).extracting(PerformanceDTO::tuneId).containsExactly(cooleys, kesh);
        assertThat(one.set()).isNotNull();
        assertThat(one.set().tunes()).extracting(tune -> tune.id()).containsExactly(cooleys, kesh);
        var two = result.added().get(1);
        assertThat(two.performances()).extracting(PerformanceDTO::listedName).containsExactly("Cooley's", "Unknown");
        assertThat(two.performances().get(1).tuneId()).isNull();
        assertThat(two.set()).isNull();
    }

    @Test
    void a_catalogue_track_with_no_tunes_gets_them_and_keeps_its_title() {
        var album = album("Arc", "Dervish");
        var cooleys = createTune("Cooley's", "reel");
        var empty = trackService.execute(new org.tunelad.track.command.AddCatalogueTrack(album.id(), "Second", 2, List.of(), accountOf(UPLOADER_TOKEN))).block();
        var audio = alices("With audio", "Dervish", "Arc");
        var withTunes = catalogue(album.id(), "Has tunes", 9);

        var result = add(album, List.of(), List.of(
                new TunesFor(empty.id(), List.of(new Listed("Cooley's", cooleys))),
                new TunesFor(audio.id(), List.of(new Listed("Cooley's", cooleys))),
                new TunesFor(withTunes.id(), List.of(new Listed("Other", null)))));

        assertThat(result.filled()).extracting(TrackDTO::id).containsExactly(empty.id());
        var filled = getTrack(empty.id());
        assertThat(filled.title()).isEqualTo("Second");
        assertThat(filled.performances()).extracting(PerformanceDTO::tuneId).containsExactly(cooleys);
        assertThat(filled.set()).isNotNull();
        assertThat(getTrack(audio.id()).performances()).hasSize(1);
        assertThat(getTrack(withTunes.id()).performances()).extracting(PerformanceDTO::listedName).containsExactly("Has tunes");
    }

    @Test
    void one_album_changed_is_announced_after_the_run() {
        var album = album("Arc", "Dervish");
        var stream = follow();
        await().atMost(Duration.ofSeconds(5)).pollDelay(Duration.ofMillis(300)).until(() -> true);

        add(album, List.of(entry(1, "One"), entry(2, "Two"), entry(3, "Three")), List.of());

        await().atMost(Duration.ofSeconds(10)).until(() -> announced(stream, "album.changed", album.id()) >= 1);
        await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> true);
        assertThat(announced(stream, "album.changed", album.id())).isEqualTo(1);
    }

    @Test
    void nothing_to_change_announces_nothing_and_an_unknown_album_is_not_found() {
        var album = album("Arc", "Dervish");
        add(album, List.of(entry(1, "One")), List.of());
        var stream = follow();
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(3)).until(() -> true);

        add(album, List.of(entry(1, "One")), List.of());

        await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> true);
        assertThat(announced(stream, "album.changed", album.id())).isZero();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> trackService.execute(new AddCatalogueTracks("none", List.of(), List.of(), false,
                accountOf(UPLOADER_TOKEN))).block()).isInstanceOf(org.tunelad.infrastructure.NotFoundException.class);
    }

    // --- Artist details ----------------------------------------------------------------------------------------------

    private ArtistDTO found(ClassifyArtist command) {
        return artistService.execute(command).block(Duration.ofSeconds(30));
    }

    @Test
    void declared_details_are_kept() {
        var id = found(new ClassifyArtist("Altan", null, List.of(), "Gweedore", null, List.of("fiddle"), null, null, "declared-edit", Set.of())).id();
        client.put().uri("/api/artists/{id}/profile", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("origin", "Gweedore", "instruments", List.of("fiddle"), "bio", "Written by alice")).exchange().expectStatus().isOk();

        var result = found(new ClassifyArtist("Altan", null, List.of(), "Donegal", 1987, List.of("flute"), "From the net", "https://example.org/altan", "wikipedia",
                Set.of("generated")));

        assertThat(result.origin()).isEqualTo("Gweedore");
        assertThat(result.instruments()).containsExactly("fiddle");
        assertThat(result.bio()).isEqualTo("Written by alice");
        assertThat(result.detailSources()).containsEntry("origin", "declared").containsEntry("bio", "declared").containsEntry("activeSince", "wikipedia");
        assertThat(result.activeSince()).isEqualTo(1987);
    }

    @Test
    void a_found_bio_keeps_its_article_and_a_better_source_replaces_a_generated_one() {
        var generated = found(new ClassifyArtist("Altan", null, List.of(), null, null, List.of(), "Altan is a band.", null, null, null, "generated", Set.of("generated")));
        assertThat(generated.bio()).isEqualTo("Altan is a band.");
        assertThat(generated.bioUrl()).isNull();

        var extract = found(new ClassifyArtist("Altan", null, List.of(), null, null, List.of(), "Altan are an Irish band.",
                "https://en.wikipedia.org/wiki/Altan_(band)", null, null, "wikipedia", Set.of("generated")));
        assertThat(extract.bio()).isEqualTo("Altan are an Irish band.");
        assertThat(extract.bioUrl()).isEqualTo("https://en.wikipedia.org/wiki/Altan_(band)");
        assertThat(extract.detailSources()).containsEntry("bio", "wikipedia");

        var again = found(new ClassifyArtist("Altan", null, List.of(), null, null, List.of(), "Altan is a band.", null, null, null, "generated", Set.of("generated")));
        assertThat(again.bio()).isEqualTo("Altan are an Irish band.");
        assertThat(again.bioUrl()).isEqualTo("https://en.wikipedia.org/wiki/Altan_(band)");
    }

    @Test
    void members_are_stored_with_their_years() {
        var band = found(new ClassifyArtist("Altan", ArtistKind.BAND, List.of("Ciaran Tourish", "Dáithí Sproule", "Nobody Dated"), null, null, List.of(), null, null, null,
                Map.of("ciaran tourish", new ClassifyArtist.Years(2003, 2008), "dáithí sproule", new ClassifyArtist.Years(2008, 2003)), "musicbrainz", Set.of()));

        assertThat(band.members()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Ciaran Tourish", 2003, 2008),
                        org.assertj.core.groups.Tuple.tuple("Dáithí Sproule", null, null),
                        org.assertj.core.groups.Tuple.tuple("Nobody Dated", null, null));
    }

    @Test
    void a_found_photo_is_checked_like_an_upload_and_never_replaces_a_declared_one() {
        var id = found(new ClassifyArtist("Altan", null, List.of(), null, null, List.of(), null, null, "musicbrainz", Set.of())).id();

        assertThat(artistService.execute(new FillArtistPhoto("Altan", "not an image".getBytes(), "wikipedia", Set.of())).block()).isNull();
        assertThat(artistService.execute(new FillArtistPhoto("Altan", new byte[3 * 1024 * 1024], "wikipedia", Set.of())).block()).isNull();
        assertThat(artistService.execute(new FillArtistPhoto("Nobody", PNG, "wikipedia", Set.of())).block()).isNull();
        assertThat(artistService.findArtistById(id).block().photoUrl()).isNull();

        var stored = artistService.execute(new FillArtistPhoto("Altan", PNG, "wikipedia", Set.of())).block();
        assertThat(stored.photoUrl()).isEqualTo("/api/artists/" + id + "/photo");
        assertThat(stored.detailSources()).containsEntry("photo", "wikipedia");
        client.get().uri("/api/artists/{id}/photo", id).exchange().expectStatus().isOk().expectBody(byte[].class).isEqualTo(PNG);

        // Not outranked: the photo stays; outranked: it is replaced
        assertThat(artistService.execute(new FillArtistPhoto("Altan", PNG, "musicbrainz", Set.of())).block()).isNull();
        assertThat(artistService.execute(new FillArtistPhoto("Altan", PNG, "musicbrainz", Set.of("wikipedia"))).block().detailSources())
                .containsEntry("photo", "musicbrainz");

        client.put().uri("/api/artists/{id}/photo", id).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(org.springframework.http.MediaType.IMAGE_PNG)
                .bodyValue(PNG).exchange().expectStatus().isNoContent();
        assertThat(artistService.execute(new FillArtistPhoto("Altan", PNG, "musicbrainz", Set.of("wikipedia", "musicbrainz"))).block()).isNull();
        assertThat(artistService.findArtistById(id).block().detailSources()).containsEntry("photo", "declared");
    }
}
