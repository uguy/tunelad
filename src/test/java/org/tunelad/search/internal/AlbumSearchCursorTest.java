package org.tunelad.search.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlbumSearchCursorTest {

    @Test
    void round_trips_an_offset() {
        assertThat(AlbumSearchCursor.decodeOffset(new AlbumSearchCursor.Offset(50).encode()))
                .isEqualTo(new AlbumSearchCursor.Offset(50));
    }

    @Test
    void round_trips_a_keyset() {
        var cursor = new AlbumSearchCursor.Keyset("ünï live", "abc");

        assertThat(AlbumSearchCursor.decodeKeyset(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void refuses_a_cursor_of_the_other_kind() {
        assertThatThrownBy(() -> AlbumSearchCursor.decodeKeyset(new AlbumSearchCursor.Offset(50).encode()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> AlbumSearchCursor.decodeOffset(new AlbumSearchCursor.Keyset("a", "abc").encode()))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void refuses_what_it_did_not_issue() {
        assertThatThrownBy(() -> AlbumSearchCursor.decodeOffset("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> AlbumSearchCursor.decodeOffset(AlbumSearchCursor.base64("o\u0000-3")))
                .isInstanceOf(BadRequestException.class);
    }
}
