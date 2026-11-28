package org.tunelad.set.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SetCursorTest {

    @Test
    void round_trips() {
        var cursor = new SetCursor(Instant.parse("2026-01-02T03:04:05.123456Z"), "abc-123");

        assertThat(SetCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejects_what_it_did_not_issue() {
        assertThatThrownBy(() -> SetCursor.decode("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SetCursor.decode("eA")).isInstanceOf(BadRequestException.class);
    }
}
