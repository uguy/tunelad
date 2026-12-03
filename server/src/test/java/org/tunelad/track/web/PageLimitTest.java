package org.tunelad.track.web;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageLimitTest {

    @Test
    void accepts_the_inclusive_range() {
        PageLimit.validate(1);
        PageLimit.validate(PageLimit.MAX);
    }

    @Test
    void rejects_limits_outside_the_range() {
        assertThatThrownBy(() -> PageLimit.validate(0))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("limit must be between 1 and 100");
        assertThatThrownBy(() -> PageLimit.validate(PageLimit.MAX + 1))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("limit must be between 1 and 100");
    }
}
