package org.tunelad.search;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.search.web.AlbumSearchPage;
import org.tunelad.search.web.AlbumSearchResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Tests for the paging of GET /api/albums/search (openspec/specs/search). */
class AlbumSearchApiTest extends AbstractApiTest {

    @Test
    void blank_query_pages_by_title() {
        createAlbums("Live", "Live", "Live", "alpha", "Beta");

        var first = search("", "&limit=2");
        var second = search("", "&limit=2&after=" + first.nextCursor());
        var third = search("", "&limit=2&after=" + second.nextCursor());

        assertThat(third.nextCursor()).isNull();
        var all = new ArrayList<>(first.items());
        all.addAll(second.items());
        all.addAll(third.items());
        assertThat(all).extracting(AlbumSearchResult::title).containsExactly("alpha", "Beta", "Live", "Live", "Live");
        assertThat(all).extracting(AlbumSearchResult::id).doesNotHaveDuplicates();
    }

    @Test
    void ranked_query_pages_by_offset() {
        createAlbums("Reel One", "Reel Two", "Reel Three", "Jigs");

        var first = search("reel", "&limit=2");
        var second = search("reel", "&limit=2&after=" + first.nextCursor());

        assertThat(first.items()).hasSize(2);
        assertThat(first.nextCursor()).isNotNull();
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
        var titles = new ArrayList<>(first.items());
        titles.addAll(second.items());
        assertThat(titles).extracting(AlbumSearchResult::title).allMatch(title -> title.startsWith("Reel"))
                .doesNotHaveDuplicates();
    }

    @Test
    void a_cursor_of_the_other_kind_is_refused() {
        createAlbums("Reel One", "Reel Two", "Reel Three");
        var ranked = search("reel", "&limit=1").nextCursor();
        var blank = search("", "&limit=1").nextCursor();

        client.get().uri(b -> b.path("/api/albums/search").query("q=&after={a}").build(ranked)).exchange()
                .expectStatus().isBadRequest();
        client.get().uri(b -> b.path("/api/albums/search").query("q=reel&after={a}").build(blank)).exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void invalid_paging_parameters() {
        for (var query : List.of("limit=0", "limit=101", "after=garbage")) {
            client.get().uri("/api/albums/search?q=" + "&" + query).exchange().expectStatus().isBadRequest();
        }
    }

    private void createAlbums(String... titles) {
        var made = new java.util.HashMap<String, Integer>();
        for (var title : titles) {
            // One Artist has one Album of a title: a repeated title comes from another Artist
            var seen = made.merge(title, 1, Integer::sum);
            var artist = seen == 1 ? "Dervish" : "Dervish " + seen;
            client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                    .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", title, "artist", artist))
                    .exchange().expectStatus().isCreated();
        }
        await().atMost(Duration.ofSeconds(10)).until(() -> search("", "").items().size() == titles.length);
    }

    private AlbumSearchPage search(String q, String more) {
        return client.get().uri(b -> b.path("/api/albums/search").query("q={q}" + more).build(q))
                .exchange().expectStatus().isOk()
                .expectBody(AlbumSearchPage.class).returnResult().getResponseBody();
    }
}
