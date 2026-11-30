package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrackCursorTest {

    @Test
    void round_trips_a_position() {
        var cursor = new TrackCursor(Instant.parse("2026-01-01T10:00:00.123456Z"), "abc-123");

        assertThat(TrackCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejects_what_it_did_not_issue() {
        assertThatThrownBy(() -> TrackCursor.decode("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> TrackCursor.decode("eA")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> TrackCursor.decode("bm90LWEtZGF0ZQBpZA")).isInstanceOf(BadRequestException.class);
    }
}
