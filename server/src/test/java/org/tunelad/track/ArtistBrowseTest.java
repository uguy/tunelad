package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.tunelad.AbstractApiTest;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTrack.Listed;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** The track spec's "List Artists" and "The Artist's Albums and Tracks". */
class ArtistBrowseTest extends AbstractApiTest {

    @Autowired
    TrackService tracks;

    /** An Artist with an Album of this title, created by hand: the Artist has no Track yet. */
    private AlbumDTO album(String title, String artist, String releaseDate) {
        var body = new java.util.HashMap<String, Object>(Map.of("title", title, "artist", artist));
        if (releaseDate != null) body.put("releaseDate", releaseDate);
        return client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange()
                .expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    private String artistId(String name) {
        return db.sql("SELECT id FROM track_artists WHERE lower(name) = lower(:n)").bind("n", name)
                .map(row -> row.get("id", String.class)).one().block();
    }

    /** A Catalogue Track by the Album's Artist with a Performance of each Tune. */
    private TrackDTO track(String albumId, String title, int position, String... tuneIds) {
        var listed = java.util.Arrays.stream(tuneIds).map(id -> new Listed("Tune " + id, id)).toArray(Listed[]::new);
        return tracks.execute(new AddCatalogueTrack(albumId, title, position, List.of(listed), accountOf(UPLOADER_TOKEN)))
                .block(Duration.ofSeconds(30));
    }

    private WebTestClient.ResponseSpec putJson(String uri, Object body, Object... vars) {
        return client.put().uri(uri, vars).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body).exchange();
    }

    private ArtistPage list(String query) {
        return client.get().uri("/api/artists" + query).exchange().expectStatus().isOk()
                .expectBody(ArtistPage.class).returnResult().getResponseBody();
    }

    private List<String> names(String query) {
        return list(query).items().stream().map(ArtistDTO::name).toList();
    }

    /** Follows the cursors of a listing, `size` Artists at a time, and returns every id in the order met. */
    private List<String> walk(String filters, int size) {
        var ids = new ArrayList<String>();
        String after = null;
        var pages = 0;
        do {
            var page = list("?limit=" + size + filters + (after == null ? "" : "&after=" + after));
            assertThat(page.items()).hasSizeLessThanOrEqualTo(size);
            page.items().forEach(item -> ids.add(item.id()));
            after = page.nextCursor();
            assertThat(++pages).isLessThan(50);
        } while (after != null);
        return ids;
    }

    // --- Filters ---------------------------------------------------------------------------------

    @Test
    void filter_by_kind() {
        album("Wired", "Lúnasa", null);
        album("Arc", "Michael McGoldrick", null);
        album("Harvest Storm", "Altan", null);
        putJson("/api/artists/{id}", Map.of("kind", "band"), artistId("Lúnasa")).expectStatus().isOk();
        putJson("/api/artists/{id}", Map.of("kind", "musician"), artistId("Michael McGoldrick")).expectStatus().isOk();

        assertThat(names("?kind=none")).containsExactly("Altan");
        assertThat(names("?kind=band")).containsExactly("Lúnasa");
        assertThat(names("?kind=musician")).containsExactly("Michael McGoldrick");
        assertThat(names("?sort=name")).containsExactly("Altan", "Lúnasa", "Michael McGoldrick");
        client.get().uri("/api/artists?kind=group").exchange().expectStatus().isBadRequest();
    }

    @Test
    void filter_by_instrument_and_name() {
        album("Arc", "Michael McGoldrick", null);
        album("Wired", "Lúnasa", null);
        album("Harvest Storm", "Altan", null);
        putJson("/api/artists/{id}/profile", Map.of("instruments", List.of("Flute", "uilleann pipes")), artistId("Michael McGoldrick")).expectStatus().isOk();
        putJson("/api/artists/{id}/profile", Map.of("instruments", List.of("fiddle")), artistId("Altan")).expectStatus().isOk();

        assertThat(names("?instrument=flute")).containsExactly("Michael McGoldrick");
        assertThat(names("?instrument=FIDDLE")).containsExactly("Altan");
        assertThat(names("?instrument=banjo")).isEmpty();
        assertThat(names("?q=ÚNA")).containsExactly("Lúnasa");
        assertThat(names("?q=an")).containsExactly("Altan");
        assertThat(names("?q=%25")).isEmpty();
    }

    @Test
    void needs_info() {
        album("Arc", "Michael McGoldrick", null);
        album("Harvest Storm", "Altan", null);
        album("Wired", "Lúnasa", null);
        putJson("/api/artists/{id}", Map.of("kind", "band"), artistId("Altan")).expectStatus().isOk();
        var full = artistId("Michael McGoldrick");
        putJson("/api/artists/{id}", Map.of("kind", "musician"), full).expectStatus().isOk();
        putJson("/api/artists/{id}/profile", Map.of("origin", "Manchester", "activeSince", 1990, "instruments", List.of("flute"),
                "bio", "A flute player"), full).expectStatus().isOk();

        assertThat(names("?needsInfo=true&sort=name")).containsExactly("Altan", "Lúnasa");
        assertThat(names("?needsInfo=false&sort=name")).containsExactly("Altan", "Lúnasa", "Michael McGoldrick");
        var byName = list("?sort=name").items().stream().collect(java.util.stream.Collectors.toMap(ArtistDTO::name, ArtistDTO::completeness));
        assertThat(byName.get("Altan")).isEqualTo(0.2);
        assertThat(byName.get("Lúnasa")).isZero();
        assertThat(byName.get("Michael McGoldrick")).isEqualTo(1.0);
        // The Artist itself says the same
        assertThat(client.get().uri("/api/artists/{id}", full).exchange().expectBody(ArtistDTO.class).returnResult().getResponseBody().completeness()).isEqualTo(1.0);
        assertThat(client.get().uri("/api/artists/{id}", artistId("Altan")).exchange().expectBody(ArtistDTO.class).returnResult().getResponseBody().completeness()).isEqualTo(0.2);
    }

    @Test
    void a_row_has_what_the_list_shows() {
        var arc = album("Arc", "Michael McGoldrick", null);
        track(arc.id(), "One", 1, createTune("The Kesh", "jig"), createTune("Cooley's", "reel"));
        putJson("/api/artists/{id}/profile", Map.of("origin", "Manchester", "instruments", List.of("uilleann pipes", "flute")), artistId("Michael McGoldrick")).expectStatus().isOk();

        var item = list("").items().getFirst();

        assertThat(item.name()).isEqualTo("Michael McGoldrick");
        assertThat(item.origin()).isEqualTo("Manchester");
        assertThat(item.instruments()).containsExactly("flute", "uilleann pipes");
        assertThat(item.trackCount()).isEqualTo(1);
        assertThat(item.albumCount()).isEqualTo(1);
        assertThat(item.tuneCount()).isEqualTo(2);
    }

    // --- Sorts -----------------------------------------------------------------------------------

    @Test
    void each_sort() {
        var tune = IntStream.range(0, 4).mapToObj(i -> createTune("Tune " + i, "reel")).toList();
        var small = album("Small", "Small Band", null);
        track(small.id(), "a", 1, tune.get(0));
        track(small.id(), "b", 2, tune.get(0));
        track(small.id(), "c", 3, tune.get(0));
        var big = album("Big One", "Big Band", null);
        var second = album("Big Two", "Big Band", null);
        for (int i = 1; i <= 3; i++) track(big.id(), "t" + i, i, tune.get(0), tune.get(1), tune.get(2));
        for (int i = 1; i <= 2; i++) track(second.id(), "u" + i, i, tune.get(3));
        album("Empty", "Aardvark", null);

        // 5 Tracks before 3 Tracks before none; the default sort is by tracks
        assertThat(names("")).containsExactly("Big Band", "Small Band", "Aardvark");
        assertThat(names("?sort=tracks")).containsExactly("Big Band", "Small Band", "Aardvark");
        assertThat(names("?sort=albums")).containsExactly("Big Band", "Aardvark", "Small Band");
        assertThat(names("?sort=tunes")).containsExactly("Big Band", "Small Band", "Aardvark");
        assertThat(names("?sort=name")).containsExactly("Aardvark", "Big Band", "Small Band");
        client.get().uri("/api/artists?sort=popularity").exchange().expectStatus().isBadRequest();
        client.get().uri("/api/artists?limit=0").exchange().expectStatus().isBadRequest();
        client.get().uri("/api/artists?limit=101").exchange().expectStatus().isBadRequest();
    }

    // --- Paging ----------------------------------------------------------------------------------

    @Test
    void a_walk_through_the_pages_neither_repeats_nor_skips() {
        var tune = createTune("The Kesh", "jig");
        // Equal counts everywhere but a few, so that ties have to be broken
        for (int i = 0; i < 9; i++) {
            var made = album("Album " + i, "Artist " + i, null);
            if (i % 3 == 0) track(made.id(), "t", 1, tune);
            if (i == 4) track(made.id(), "u", 2, tune);
        }
        var everyone = new HashSet<>(walk("&sort=name", 100));
        assertThat(everyone).hasSize(9);

        for (var sort : List.of("tracks", "albums", "tunes", "name")) {
            var all = walk("&sort=" + sort, 100);
            for (var size : List.of(1, 2, 4)) {
                var paged = walk("&sort=" + sort, size);
                assertThat(paged).as("sort %s by %d", sort, size).containsExactlyElementsOf(all).doesNotHaveDuplicates();
            }
        }
        // Filters keep the walk whole too
        assertThat(walk("&needsInfo=true&sort=tracks", 2)).hasSize(9);
    }

    @Test
    void a_cursor_of_another_sort_or_a_made_up_one_is_refused() {
        album("A", "One", null);
        album("B", "Two", null);
        var next = list("?limit=1&sort=name").nextCursor();
        assertThat(next).isNotNull();

        client.get().uri("/api/artists?sort=tracks&after=" + next).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/artists?after=not-a-cursor").exchange().expectStatus().isBadRequest();
    }

    // --- Albums and Tracks of an Artist ----------------------------------------------------------

    @Test
    void albums_of_an_artist() {
        var wired = album("Wired", "Michael McGoldrick", "2005-03-01");
        var arc = album("Arc", "Michael McGoldrick", "2018-09-14");
        var undated = album("Aaa", "Michael McGoldrick", null);
        album("Other", "Dervish", "2020-01-01");

        var albums = client.get().uri("/api/artists/{id}/albums", artistId("Michael McGoldrick")).exchange().expectStatus().isOk()
                .expectBodyList(AlbumDTO.class).returnResult().getResponseBody();

        assertThat(albums).extracting(AlbumDTO::id).containsExactly(arc.id(), wired.id(), undated.id());
    }

    @Test
    void albums_of_an_artist_without_any() {
        album("Arc", "Dervish", null);
        putJson("/api/artists/{id}/profile", Map.of("origin", "Sligo"), artistId("Dervish")).expectStatus().isOk();
        db.sql("DELETE FROM track_albums").then().block();

        client.get().uri("/api/artists/{id}/albums", artistId("Dervish")).exchange().expectStatus().isOk()
                .expectBodyList(AlbumDTO.class).hasSize(0);
    }

    @Test
    void tracks_of_an_artist_with_their_performances() {
        var kesh = createTune("The Kesh", "jig");
        var cooleys = createTune("Cooley's", "reel");
        var arc = album("Arc", "Michael McGoldrick", null);
        var first = track(arc.id(), "One", 1, kesh);
        var second = track(arc.id(), "Two", 2, kesh, cooleys);
        var third = track(arc.id(), "Three", 3, cooleys);
        var other = album("Other", "Dervish", null);
        track(other.id(), "Not his", 1, kesh);
        var id = artistId("Michael McGoldrick");

        var page = client.get().uri("/api/artists/{id}/tracks?limit=2", id).exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
        // Most recent first
        assertThat(page.items()).extracting(TrackDTO::id).containsExactly(third.id(), second.id());
        assertThat(page.items().get(1).performances()).extracting(PerformanceDTO::tuneName).containsExactly("The Kesh", "Cooley's");
        assertThat(page.nextCursor()).isNotNull();

        var rest = client.get().uri("/api/artists/{id}/tracks?limit=2&after={after}", id, page.nextCursor()).exchange().expectStatus().isOk()
                .expectBody(TrackPage.class).returnResult().getResponseBody();
        assertThat(rest.items()).extracting(TrackDTO::id).containsExactly(first.id());
        assertThat(rest.nextCursor()).isNull();
        client.get().uri("/api/artists/{id}/tracks?limit=0", id).exchange().expectStatus().isBadRequest();
        client.get().uri("/api/artists/{id}/tracks?after=nope", id).exchange().expectStatus().isBadRequest();
    }

    @Test
    void top_tunes() {
        var kesh = createTune("The Kesh", "jig");
        var cooleys = createTune("Cooley's", "reel");
        var other = createTune("Drowsy Maggie", "reel");
        var arc = album("Arc", "Michael McGoldrick", null);
        track(arc.id(), "One", 1, kesh, cooleys);
        track(arc.id(), "Two", 2, kesh, cooleys);
        track(arc.id(), "Three", 3, kesh);
        track(arc.id(), "Four", 4, kesh, kesh);
        track(album("Other", "Dervish", null).id(), "Not his", 1, other);

        var artist = client.get().uri("/api/artists/{id}", artistId("Michael McGoldrick")).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();

        // Counted in Tracks, not Performances: the Kesh twice on one Track still counts once
        assertThat(artist.topTunes()).extracting(ArtistDTO.TopTune::name, ArtistDTO.TopTune::trackCount, t -> t.danceType().name())
                .containsExactly(org.assertj.core.groups.Tuple.tuple("The Kesh", 4L, "JIG"), org.assertj.core.groups.Tuple.tuple("Cooley's", 2L, "REEL"));
    }

    @Test
    void at_most_ten_top_tunes() {
        var arc = album("Arc", "Michael McGoldrick", null);
        var many = IntStream.range(0, 12).mapToObj(i -> createTune("Tune " + i, "reel")).toArray(String[]::new);
        track(arc.id(), "All", 1, many);

        var artist = client.get().uri("/api/artists/{id}", artistId("Michael McGoldrick")).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();

        assertThat(artist.topTunes()).hasSize(10);
    }

    @Test
    void an_unknown_artist_is_not_found() {
        client.get().uri("/api/artists/{id}/albums", "none").exchange().expectStatus().isNotFound();
        client.get().uri("/api/artists/{id}/tracks", "none").exchange().expectStatus().isNotFound();
        client.get().uri("/api/artists/{id}", "none").exchange().expectStatus().isNotFound();
    }
}
