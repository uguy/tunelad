package org.tunelad.track.web;

import org.tunelad.infrastructure.BadRequestException;

final class PageLimit {

    static final int MAX = 100;

    private PageLimit() {
    }

    static void validate(int limit) {
        if (limit < 1 || limit > MAX) {
            throw new BadRequestException("limit must be between 1 and " + MAX);
        }
    }
}
