package org.tunelad.track.command;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PerformanceInputTest {

    @Test
    void accepts_values_at_their_limits() {
        var input = new PerformanceInput(PerformanceInput.MAX_OFFSET, "k".repeat(PerformanceInput.MAX_KEY),
                "n".repeat(PerformanceInput.MAX_NOTES), "a".repeat(PerformanceInput.MAX_ABC));

        input.validate();
    }

    @Test
    void rejects_offsets_outside_the_allowed_range() {
        assertRejected(new PerformanceInput(-1d, null, null, null));
        assertRejected(new PerformanceInput(PerformanceInput.MAX_OFFSET + 1, null, null, null));
        assertRejected(new PerformanceInput(Double.NaN, null, null, null));
    }

    @Test
    void rejects_keys_notes_and_transcriptions_over_their_limits() {
        assertRejected(new PerformanceInput(null, "k".repeat(PerformanceInput.MAX_KEY + 1), null, null));
        assertRejected(new PerformanceInput(null, null, "n".repeat(PerformanceInput.MAX_NOTES + 1), null));
        assertRejected(new PerformanceInput(null, null, null, "a".repeat(PerformanceInput.MAX_ABC + 1)));
    }

    @Test
    void cleans_blank_and_surrounding_whitespace_from_optional_text() {
        var input = new PerformanceInput(null, " Em ", "  ", " X:1 ");

        assertThat(input.cleanKey()).isEqualTo("Em");
        assertThat(input.cleanNotes()).isNull();
        assertThat(input.cleanAbc()).isEqualTo("X:1");
    }

    private static void assertRejected(PerformanceInput input) {
        assertThatThrownBy(input::validate).isInstanceOf(BadRequestException.class);
    }
}
