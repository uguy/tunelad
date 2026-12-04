package org.tunelad.track;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import reactor.core.Disposable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The track spec's "An Artist has details", "Details record where they come from", "A Band's members have years" and
 * "The Artist shows its details and counts".
 */
class ArtistDetailsIT extends AbstractApiTest {

    @Autowired
    TrackService tracks;

    @Autowired
    ArtistService artistService;

    private final List<Disposable> streams = new ArrayList<>();

    @AfterEach
    void closeStreams() {
        streams.forEach(Disposable::dispose);
    }

    private String artist(String name) {
        upload(Map.of("title", "Track by " + name, "description", "A reel", "artist", name), KNEES_UP_MP3).expectStatus().isCreated();
        return db.sql("SELECT id FROM track_artists WHERE lower(name) = lower(:n)").bind("n", name)
                .map(row -> row.get("id", String.class)).one().block();
    }

    private WebTestClient.ResponseSpec put(String uri, Object body, String token, Object... vars) {
        return client.put().uri(uri, vars).headers(h -> {
            if (token != null) h.setBearerAuth(token);
        }).contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange();
    }

    private WebTestClient.ResponseSpec profile(String id, Map<String, Object> body) {
        return put("/api/artists/{id}/profile", body, UPLOADER_TOKEN, id);
    }

    private ArtistDTO get(String id) {
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    private String band(String name) {
        var id = artist(name);
        put("/api/artists/{id}", Map.of("kind", "band"), UPLOADER_TOKEN, id).expectStatus().isOk();
        return id;
    }

    private WebTestClient.ResponseSpec setMembers(String id, Object... members) {
        return put("/api/artists/{id}/members", Map.of("members", List.of(members)), UPLOADER_TOKEN, id);
    }

    // --- An Artist has details -------------------------------------------------------------------

    @Test
    void complete_the_details() {
        var id = artist("Michael McGoldrick");

        var body = profile(id, Map.of("origin", "Manchester", "activeSince", 1990, "instruments", List.of("flute", "uilleann pipes")))
                .expectStatus().isOk().expectBody(ArtistDTO.class).returnResult().getResponseBody();

        assertThat(body.origin()).isEqualTo("Manchester");
        var stored = get(id);
        assertThat(stored.origin()).isEqualTo("Manchester");
        assertThat(stored.activeSince()).isEqualTo(1990);
        assertThat(stored.instruments()).containsExactly("flute", "uilleann pipes");
        assertThat(stored.bio()).isNull();
        assertThat(stored.website()).isNull();
    }

    @Test
    void invalid_website() {
        var id = artist("Michael McGoldrick");
        profile(id, Map.of("bio", "Flute player")).expectStatus().isOk();

        profile(id, Map.of("website", "javascript:alert(1)")).expectStatus().isBadRequest();

        // Refused as a whole: the details are what they were
        assertThat(get(id).bio()).isEqualTo("Flute player");
    }

    @Test
    void invalid_year() {
        var id = artist("Michael McGoldrick");

        profile(id, Map.of("activeSince", 90)).expectStatus().isBadRequest();
        profile(id, Map.of("activeSince", "ninety")).expectStatus().isBadRequest();

        assertThat(get(id).activeSince()).isNull();
    }

    @Test
    void clear_a_field() {
        var id = artist("Michael McGoldrick");
        profile(id, Map.of("bio", "Flute player", "origin", "Manchester")).expectStatus().isOk();

        profile(id, Map.of("origin", "Manchester")).expectStatus().isOk();

        var stored = get(id);
        assertThat(stored.bio()).isNull();
        assertThat(stored.origin()).isEqualTo("Manchester");
        assertThat(stored.detailSources()).doesNotContainKey("bio");
    }

    @Test
    void unknown_artist() {
        profile("no-such-artist", Map.of("origin", "Manchester")).expectStatus().isNotFound();
    }

    @Test
    void unauthenticated() {
        var id = artist("Michael McGoldrick");

        put("/api/artists/{id}/profile", Map.of("origin", "Manchester"), null, id).expectStatus().isUnauthorized();

        assertThat(get(id).origin()).isNull();
    }

    @Test
    void the_profile_leaves_the_kind_and_members_alone() {
        var lunasa = band("Lúnasa");
        setMembers(lunasa, "Kevin Crawford").expectStatus().isOk();

        profile(lunasa, Map.of("origin", "Dublin")).expectStatus().isOk();

        var stored = get(lunasa);
        assertThat(stored.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(stored.members()).extracting(ArtistDTO.Ref::name).containsExactly("Kevin Crawford");
    }

    @Test
    void artist_changed_reaches_a_live_client() {
        var id = artist("Michael McGoldrick");
        var live = follow();
        // The stream is open once it has answered: give it a moment before changing anything
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);

        profile(id, Map.of("origin", "Manchester")).expectStatus().isOk();
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "artist.changed", id));

        live.clear();
        put("/api/artists/{id}", Map.of("kind", "band"), UPLOADER_TOKEN, id).expectStatus().isOk();
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "artist.changed", id));

        live.clear();
        setMembers(id, "Kevin Crawford").expectStatus().isOk();
        await().atMost(Duration.ofSeconds(15)).until(() -> announced(live, "artist.changed", id));
    }

    private List<String> follow() {
        var received = new CopyOnWriteArrayList<String>();
        var result = client.get().uri("/api/live").accept(MediaType.TEXT_EVENT_STREAM).exchange()
                .returnResult(new ParameterizedTypeReference<ServerSentEvent<String>>() {});
        streams.add(result.getResponseBody().filter(event -> event.event() != null)
                .subscribe(event -> received.add(event.event() + ":" + event.data()), error -> { }));
        return received;
    }

    private static boolean announced(List<String> stream, String name, String id) {
        return stream.stream().anyMatch(line -> line.startsWith(name + ":") && line.contains("\"" + id + "\""));
    }

    // --- Details record where they come from -----------------------------------------------------

    private ArtistDTO found(String name, String origin, Integer activeSince, List<String> instruments, String bio, String source, Set<String> outranks) {
        return artistService.execute(new ClassifyArtist(name, null, List.of(), origin, activeSince, instruments, bio, null, source, outranks)).block();
    }

    @Test
    void edit_makes_it_declared() {
        var id = found("Altan", "Donegal", null, List.of(), null, "wikipedia", Set.of()).id();
        assertThat(get(id).detailSources()).containsEntry("origin", "wikipedia");

        profile(id, Map.of("origin", "Gweedore")).expectStatus().isOk();

        assertThat(get(id).detailSources()).containsEntry("origin", "declared");
    }

    @Test
    void found_value_does_not_replace_a_declared_one() {
        var id = artist("Altan");
        profile(id, Map.of("bio", "Alice wrote this", "instruments", List.of("fiddle"))).expectStatus().isOk();

        // Even a source that outranks everything but declared values
        found("Altan", "Donegal", 1987, List.of("flute"), "A found bio", "thesession", Set.of("wikipedia"));

        var stored = get(id);
        assertThat(stored.bio()).isEqualTo("Alice wrote this");
        assertThat(stored.instruments()).containsExactly("fiddle");
        assertThat(stored.detailSources()).containsEntry("bio", "declared").containsEntry("instruments", "declared");
        // What was empty was filled
        assertThat(stored.origin()).isEqualTo("Donegal");
        assertThat(stored.activeSince()).isEqualTo(1987);
        assertThat(stored.detailSources()).containsEntry("origin", "thesession").containsEntry("activeSince", "thesession");
    }

    @Test
    void found_value_fills_an_empty_one() {
        var id = found("Altan", "Donegal", 1987, List.of("fiddle", "flute"), "A band", "thesession", Set.of()).id();

        var stored = get(id);
        assertThat(stored.origin()).isEqualTo("Donegal");
        assertThat(stored.instruments()).containsExactly("fiddle", "flute");
        assertThat(stored.bio()).isEqualTo("A band");
        assertThat(stored.detailSources()).containsEntry("origin", "thesession").containsEntry("instruments", "thesession")
                .containsEntry("bio", "thesession");
    }

    @Test
    void found_value_replaces_one_of_a_lower_priority_source_only() {
        var id = found("Altan", "Donegal", null, List.of("fiddle"), null, "wikipedia", Set.of()).id();

        found("Altan", "Gweedore", null, List.of("flute"), null, "thesession", Set.of());
        assertThat(get(id).origin()).isEqualTo("Donegal");
        assertThat(get(id).instruments()).containsExactly("fiddle");

        found("Altan", "Gweedore", null, List.of("flute"), null, "thesession", Set.of("wikipedia"));
        var stored = get(id);
        assertThat(stored.origin()).isEqualTo("Gweedore");
        assertThat(stored.instruments()).containsExactly("flute");
        assertThat(stored.detailSources()).containsEntry("origin", "thesession").containsEntry("instruments", "thesession");
    }

    @Test
    void an_invalid_found_year_or_website_is_left_out() {
        var id = artistService.execute(new ClassifyArtist("Altan", null, List.of(), null, 90, null, null, "javascript:alert(1)", "wikipedia", Set.of())).block().id();

        var stored = get(id);
        assertThat(stored.activeSince()).isNull();
        assertThat(stored.website()).isNull();
    }

    @Test
    void a_found_album_description_is_marked_with_its_source() {
        var found = tracks.execute(new FillAlbum(null, "Altan", "Harvest Storm", null, null, "A 1992 album", "wikipedia", Set.of())).block();

        var album = client.get().uri("/api/albums/{id}", found.id()).exchange().expectStatus().isOk()
                .expectBody(AlbumDTO.class).returnResult().getResponseBody();
        assertThat(album.description()).isEqualTo("A 1992 album");
        assertThat(album.detailSources()).containsEntry("description", "wikipedia");

        // A source of the same priority does not replace it
        tracks.execute(new FillAlbum(found.id(), null, null, null, null, "Another", "thesession", Set.of())).block();
        assertThat(client.get().uri("/api/albums/{id}", found.id()).exchange().expectBody(AlbumDTO.class)
                .returnResult().getResponseBody().description()).isEqualTo("A 1992 album");
    }

    // --- A Band's members have years -------------------------------------------------------------

    @Test
    void members_with_years() {
        var lunasa = band("Lúnasa");

        var body = setMembers(lunasa, Map.of("name", "Michael McGoldrick", "from", 2003, "until", 2008))
                .expectStatus().isOk().expectBody(ArtistDTO.class).returnResult().getResponseBody();

        assertThat(body.members()).singleElement().satisfies(member -> {
            assertThat(member.from()).isEqualTo(2003);
            assertThat(member.until()).isEqualTo(2008);
        });
        var member = get(lunasa).members().getFirst();
        assertThat(member.name()).isEqualTo("Michael McGoldrick");
        assertThat(member.from()).isEqualTo(2003);
        assertThat(member.until()).isEqualTo(2008);
        var bands = get(member.id()).bands();
        assertThat(bands).singleElement().satisfies(band -> {
            assertThat(band.name()).isEqualTo("Lúnasa");
            assertThat(band.from()).isEqualTo(2003);
            assertThat(band.until()).isEqualTo(2008);
        });
    }

    @Test
    void years_are_optional_and_mix_with_plain_names() {
        var lunasa = band("Lúnasa");

        setMembers(lunasa, "Kevin Crawford", Map.of("name", "Cillian Vallely", "from", 1997)).expectStatus().isOk();

        assertThat(get(lunasa).members()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Cillian Vallely", 1997, null),
                        org.assertj.core.groups.Tuple.tuple("Kevin Crawford", null, null));
    }

    @Test
    void plain_names_still_work() {
        var lunasa = band("Lúnasa");

        setMembers(lunasa, "Kevin Crawford", "Trevor Hutchinson").expectStatus().isOk();

        assertThat(get(lunasa).members()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Kevin Crawford", null, null),
                        org.assertj.core.groups.Tuple.tuple("Trevor Hutchinson", null, null));
    }

    // --- Set a Musician's Bands -----------------------------------------------------------------

    private WebTestClient.ResponseSpec setBands(String id, String token, Object... bands) {
        return put("/api/artists/{id}/bands", Map.of("bands", List.of(bands)), token, id);
    }

    @Test
    void set_a_musicians_bands_from_its_side() {
        var mcgoldrick = artist("Michael McGoldrick");
        var lunasa = band("Lúnasa");
        setMembers(lunasa, "Kevin Crawford").expectStatus().isOk();
        var flook = band("Flook");
        setMembers(flook, "Michael McGoldrick").expectStatus().isOk();
        recorded.clear();

        var body = setBands(mcgoldrick, UPLOADER_TOKEN, Map.of("name", " lúnasa ", "from", 2003, "until", 2008), Map.of("name", "Capercaillie"))
                .expectStatus().isOk().expectBody(ArtistDTO.class).returnResult().getResponseBody();

        assertThat(body.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(get(mcgoldrick).bands()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Capercaillie", null, null),
                        org.assertj.core.groups.Tuple.tuple("Lúnasa", 2003, 2008));
        // The Band keeps its other members and lists the Musician with the years
        assertThat(get(lunasa).members()).extracting(ArtistDTO.Ref::name, ArtistDTO.Ref::from, ArtistDTO.Ref::until)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Kevin Crawford", null, null),
                        org.assertj.core.groups.Tuple.tuple("Michael McGoldrick", 2003, 2008));
        assertThat(get(flook).members()).isEmpty();
        var capercaillie = get(body.bands().getFirst().id());
        assertThat(capercaillie.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(capercaillie.kindSource()).isEqualTo("declared");
        assertThat(recorded.artistChanges()).allSatisfy(changed -> assertThat(changed.origin()).isEqualTo(org.tunelad.infrastructure.Origin.ACCOUNT))
                .extracting(changed -> changed.artistId())
                .containsExactlyInAnyOrder(mcgoldrick, lunasa, capercaillie.id(), flook);

        // Refusals change nothing
        setBands(lunasa, UPLOADER_TOKEN, Map.of("name", "Altan")).expectStatus().isEqualTo(409);
        setBands(mcgoldrick, UPLOADER_TOKEN, Map.of("name", "Kevin Crawford")).expectStatus().isEqualTo(409);
        setBands(mcgoldrick, UPLOADER_TOKEN, Map.of("name", "michael mcgoldrick")).expectStatus().isBadRequest();
        setBands(mcgoldrick, UPLOADER_TOKEN, Map.of("name", "Flook", "from", 2008, "until", 2003)).expectStatus().isBadRequest();
        setBands(mcgoldrick, null, Map.of("name", "Flook")).expectStatus().isUnauthorized();
        setBands("no-such-artist", UPLOADER_TOKEN, Map.of("name", "Flook")).expectStatus().isNotFound();
        assertThat(get(mcgoldrick).bands()).extracting(ArtistDTO.Ref::name).containsExactly("Capercaillie", "Lúnasa");
        assertThat(db.sql("SELECT count(*) AS n FROM track_artists WHERE lower(name) = 'altan'").map(row -> row.get("n", Long.class)).one().block()).isZero();

        // An empty list leaves no Band
        setBands(mcgoldrick, UPLOADER_TOKEN).expectStatus().isOk();
        assertThat(get(mcgoldrick).bands()).isEmpty();
        assertThat(get(lunasa).members()).extracting(ArtistDTO.Ref::name).containsExactly("Kevin Crawford");
    }

    // --- The Artist shows its details and counts -------------------------------------------------

    @Test
    void counts() {
        var a = createTune("The Kesh", "jig");
        var b = createTune("Cooley's", "reel");
        var c = createTune("Drowsy Maggie", "reel");
        var first = createSet(a, b).id();
        var second = createSet(b, c).id();
        var parts = new HashMap<String, String>(Map.of("description", "A set", "artist", "Altan", "album", "Harvest Storm"));
        upload(withTitle(parts, "One", first), KNEES_UP_MP3).expectStatus().isCreated();
        upload(withTitle(parts, "Two", second), MOSSY_BANKS_MP3).expectStatus().isCreated();
        // Another Artist's Track counts for nobody else
        upload(Map.of("title", "Other", "artist", "Dervish"), KNEES_UP_MP3).expectStatus().isCreated();
        var id = db.sql("SELECT id FROM track_artists WHERE name = 'Altan'").map(row -> row.get("id", String.class)).one().block();

        var stored = get(id);

        assertThat(stored.trackCount()).isEqualTo(2);
        assertThat(stored.albumCount()).isEqualTo(1);
        assertThat(stored.tuneCount()).isEqualTo(3);
    }

    private static Map<String, String> withTitle(Map<String, String> parts, String title, String setId) {
        var all = new HashMap<>(parts);
        all.put("title", title);
        all.put("setId", setId);
        return all;
    }

    @Test
    void counts_of_an_artist_with_nothing() {
        var id = found("Altan", null, null, List.of(), null, "wikipedia", Set.of()).id();

        var stored = get(id);

        assertThat(stored.trackCount()).isZero();
        assertThat(stored.albumCount()).isZero();
        assertThat(stored.tuneCount()).isZero();
        assertThat(stored.instruments()).isEmpty();
        assertThat(stored.photoUrl()).isNull();
    }

    // --- Rename an Artist ------------------------------------------------------------------------

    @Autowired
    org.tunelad.EventRecorder recorded;

    private WebTestClient.ResponseSpec rename(String id, Object name, String token) {
        var body = new HashMap<String, Object>();
        body.put("name", name);
        return put("/api/artists/{id}/name", body, token, id);
    }

    @Test
    void rename_an_artist_everywhere_its_name_shows() {
        upload(Map.of("title", "Morning Dew", "description", "A reel", "artist", "Lunasa", "album", "Sirius"), KNEES_UP_MP3)
                .expectStatus().isCreated();
        var id = db.sql("SELECT id FROM track_artists WHERE name = 'Lunasa'").map(row -> row.get("id", String.class)).one().block();
        var track = db.sql("SELECT id FROM track_tracks WHERE artist_id = :id").bind("id", id).map(row -> row.get("id", String.class)).one().block();
        // The search copies exist before the rename, so that they cannot be written after it with the old name
        await().atMost(Duration.ofSeconds(15)).until(() -> count("search_tracks", "artist_id = '" + id + "'") == 1
                && count("search_albums", "artist_id = '" + id + "'") == 1);

        var body = rename(id, "  Lúnasa ", UPLOADER_TOKEN).expectStatus().isOk().expectBody(ArtistDTO.class).returnResult().getResponseBody();

        assertThat(body.name()).isEqualTo("Lúnasa");
        assertThat(get(id).name()).isEqualTo("Lúnasa");
        assertThat(recorded.artistChanges()).anySatisfy(changed -> {
            assertThat(changed.origin()).isEqualTo(org.tunelad.infrastructure.Origin.ACCOUNT);
            assertThat(changed.artist().name()).isEqualTo("Lúnasa");
        });
        assertThat(client.get().uri("/api/tracks/{id}", track).exchange().expectStatus().isOk()
                .expectBody(TrackDTO.class).returnResult().getResponseBody().artist()).isEqualTo("Lúnasa");
        assertThat(client.get().uri("/api/albums").exchange().expectStatus().isOk()
                .expectBody(AlbumPage.class).returnResult().getResponseBody().items())
                .extracting(AlbumDTO::artist).containsExactly("Lúnasa");
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(client.get().uri("/api/tracks/search?q=morning").exchange().expectStatus().isOk()
                    .expectBody(TrackPage.class).returnResult().getResponseBody().items())
                    .extracting(TrackDTO::artist).containsExactly("Lúnasa");
            assertThat(client.get().uri("/api/albums/search?q=sirius").exchange().expectStatus().isOk()
                    .expectBody(org.tunelad.search.web.AlbumSearchPage.class).returnResult().getResponseBody().items())
                    .extracting(org.tunelad.search.web.AlbumSearchResult::artist).containsExactly("Lúnasa");
        });
    }

    @Test
    void a_rename_is_refused_when_the_name_is_taken_blank_or_too_long() {
        var lunasa = band("Lunasa");
        artist("Altan");

        rename(lunasa, " altan ", UPLOADER_TOKEN).expectStatus().isEqualTo(409);
        rename(lunasa, "   ", UPLOADER_TOKEN).expectStatus().isBadRequest();
        rename(lunasa, null, UPLOADER_TOKEN).expectStatus().isBadRequest();
        rename(lunasa, "x".repeat(201), UPLOADER_TOKEN).expectStatus().isBadRequest();
        rename(lunasa, "Lúnasa", null).expectStatus().isUnauthorized();
        rename("no-such-artist", "Lúnasa", UPLOADER_TOKEN).expectStatus().isNotFound();

        assertThat(get(lunasa).name()).isEqualTo("Lunasa");
    }

    @Test
    void a_rename_keeps_the_kind_and_a_kind_alone_keeps_the_name() {
        var lunasa = band("Lunasa");

        // Its own name in another case is no clash
        rename(lunasa, "LUNASA", UPLOADER_TOKEN).expectStatus().isOk();
        assertThat(get(lunasa).kind()).isEqualTo(ArtistKind.BAND);

        var kind = new HashMap<String, Object>();
        kind.put("kind", null);
        put("/api/artists/{id}", kind, UPLOADER_TOKEN, lunasa).expectStatus().isOk();
        var stored = get(lunasa);
        assertThat(stored.kind()).isNull();
        assertThat(stored.name()).isEqualTo("LUNASA");
    }
}
