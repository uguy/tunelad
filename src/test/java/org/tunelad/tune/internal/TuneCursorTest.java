package org.tunelad.tune.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TuneCursorTest {

    @Test
    void round_trips_any_name() {
        var cursor = new TuneCursor("the kesh (jig) / ünï", "abc-123");

        assertThat(TuneCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void round_trips_an_empty_name() {
        var cursor = new TuneCursor("", "abc");

        assertThat(TuneCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejects_what_it_did_not_issue() {
        assertThatThrownBy(() -> TuneCursor.decode("garbage!")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> TuneCursor.decode("eA")).isInstanceOf(BadRequestException.class);
    }
}
