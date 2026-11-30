package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for the paging of GET /api/albums (openspec/specs/track). */
class AlbumPagingTest extends AbstractApiTest {

    @Test
    void first_page_and_following_the_cursor() {
        for (var i = 0; i < 5; i++) {
            createAlbum("Album " + i);
        }

        var first = page("limit=2");
        var second = page("limit=2&after=" + first.nextCursor());
        var third = page("limit=2&after=" + second.nextCursor());

        assertThat(first.items()).hasSize(2);
        assertThat(second.items()).hasSize(2);
        assertThat(third.items()).hasSize(1);
        assertThat(third.nextCursor()).isNull();
        assertThat(List.of(first, second, third).stream().flatMap(p -> p.items().stream()).map(AlbumDTO::title))
                .containsExactly("Album 0", "Album 1", "Album 2", "Album 3", "Album 4");
    }

    @Test
    void the_default_page_holds_fifty() {
        for (var i = 0; i < 51; i++) {
            createAlbum("Album %02d".formatted(i));
        }

        var page = page("");

        assertThat(page.items()).hasSize(50);
        assertThat(page.nextCursor()).isNotNull();
    }

    @Test
    void same_title_across_a_page_boundary() {
        for (var i = 0; i < 3; i++) {
            // One Artist has one Album of a title (ignoring case): the three come from three Artists
            createAlbum("Live", "Artist " + i);
        }

        var first = page("limit=2");
        var second = page("limit=2&after=" + first.nextCursor());

        var ids = new ArrayList<>(first.items().stream().map(AlbumDTO::id).toList());
        ids.addAll(second.items().stream().map(AlbumDTO::id).toList());
        assertThat(ids).hasSize(3).doesNotHaveDuplicates();
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void last_page_has_no_cursor() {
        createAlbum("One");
        createAlbum("Two");

        assertThat(page("limit=2").nextCursor()).isNull();
    }

    @Test
    void invalid_paging_parameters() {
        for (var query : List.of("limit=0", "limit=101", "after=garbage",
                "after=" + java.util.Base64.getUrlEncoder().encodeToString("x".getBytes()))) {
            client.get().uri("/api/albums?" + query).exchange().expectStatus().isBadRequest();
        }
    }

    private void createAlbum(String title) {
        createAlbum(title, "Dervish");
    }

    private void createAlbum(String title, String artist) {
        client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", title, "artist", artist))
                .exchange().expectStatus().isCreated();
    }

    private AlbumPage page(String query) {
        return client.get().uri("/api/albums?" + query).exchange().expectStatus().isOk()
                .expectBody(AlbumPage.class).returnResult().getResponseBody();
    }
}
