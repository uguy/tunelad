package org.tunelad.track.internal;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Year;

/** The small rules several Artist services share: blank text, years and the conflict answer. */
final class ArtistRules {

    private ArtistRules() {
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static boolean isYear(int year) {
        return year >= 1000 && year <= Year.now().getValue();
    }

    /** Why these years cannot be those of a membership; null when they can. */
    static String years(Integer from, Integer until) {
        if (from != null && !isYear(from) || until != null && !isYear(until)) {
            return "A membership year is not a year.";
        }
        return from != null && until != null && until < from ? "A membership cannot end before it starts." : null;
    }

    static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
