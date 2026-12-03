package org.tunelad.track.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Where a page of Artists ends: the sort key of its last Artist, which is its count (for the sorts by count, else
 * zero), its lower-cased name and its id. Handed to clients as an opaque string, so the way Artists are paged can change.
 */
record ArtistCursor(ArtistQuery.Sort sort, long count, String nameKey, String id) {

    private static final String INVALID = "Not a valid cursor";
    private static final String SEPARATOR = "\u0000";

    String encode() {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((sort.name() + SEPARATOR + count + SEPARATOR + nameKey + SEPARATOR + id).getBytes(StandardCharsets.UTF_8));
    }

    /** Fails with 400 when the text is not a cursor issued here for this sort. */
    static ArtistCursor decode(String cursor, ArtistQuery.Sort sort) {
        try {
            var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEPARATOR, -1);
            if (parts.length != 4 || parts[3].isEmpty() || ArtistQuery.Sort.valueOf(parts[0]) != sort) {
                throw new BadRequestException(INVALID);
            }
            return new ArtistCursor(sort, Long.parseLong(parts[1]), parts[2], parts[3]);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(INVALID);
        }
    }
}
