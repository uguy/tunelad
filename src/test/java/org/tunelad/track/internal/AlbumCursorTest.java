package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AlbumCursorTest {

    @Test
    void round_trips_any_title() {
        var cursor = new AlbumCursor("Ünï (live) / 2", "abc-123");

        assertThat(AlbumCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejects_what_it_did_not_issue() {
        assertThatThrownBy(() -> AlbumCursor.decode("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> AlbumCursor.decode("eA")).isInstanceOf(BadRequestException.class);
    }
}
