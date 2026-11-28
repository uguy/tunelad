package org.tunelad.search.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchCursorTest {

    @Test
    void round_trips_an_offset() {
        assertThat(SearchCursor.decodeOffset(new SearchCursor.Offset(50).encode())).isEqualTo(new SearchCursor.Offset(50));
    }

    @Test
    void round_trips_a_keyset() {
        var cursor = new SearchCursor.Keyset(Instant.parse("2026-01-01T10:00:00.123456Z"), "abc");

        assertThat(SearchCursor.decodeKeyset(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void refuses_a_cursor_of_the_other_kind() {
        assertThatThrownBy(() -> SearchCursor.decodeKeyset(new SearchCursor.Offset(50).encode())).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SearchCursor.decodeOffset(new SearchCursor.Keyset(Instant.now(), "abc").encode())).isInstanceOf(BadRequestException.class);
    }

    @Test
    void refuses_what_it_did_not_issue() {
        assertThatThrownBy(() -> SearchCursor.decodeOffset("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SearchCursor.decodeOffset(SearchCursor.base64("o\u0000-3"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SearchCursor.decodeOffset(SearchCursor.base64("o\u0000x"))).isInstanceOf(BadRequestException.class);
    }
}
