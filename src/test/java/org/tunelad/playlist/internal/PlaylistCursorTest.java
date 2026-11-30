package org.tunelad.playlist.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaylistCursorTest {

    @Test
    void round_trips() {
        var cursor = new PlaylistCursor(Instant.parse("2026-01-02T03:04:05.123456Z"), "42");

        assertThat(PlaylistCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejects_what_it_did_not_issue() {
        assertThatThrownBy(() -> PlaylistCursor.decode("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> PlaylistCursor.decode("eA")).isInstanceOf(BadRequestException.class);
    }
}
