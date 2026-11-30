package org.tunelad.set.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/**
 * Where a page of Sets ends: the sort key (creation time, id) of its last Set. Handed to clients as an opaque string,
 * so the way Sets are paged can change.
 */
record SetCursor(Instant createdAt, String id) {

	private static final String INVALID = "Not a valid cursor";
	private static final String SEPARATOR = "\u0000";

	String encode() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((createdAt + SEPARATOR + id).getBytes(StandardCharsets.UTF_8));
	}

	static SetCursor decode(String cursor) {
		try {
			var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEPARATOR, -1);
			if (parts.length != 2 || parts[1].isEmpty()) {
				throw new BadRequestException(INVALID);
			}
			return new SetCursor(Instant.parse(parts[0]), parts[1]);
		} catch (IllegalArgumentException | DateTimeParseException e) {
			throw new BadRequestException(INVALID);
		}
	}
}
