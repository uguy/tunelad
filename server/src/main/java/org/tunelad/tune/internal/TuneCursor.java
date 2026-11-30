package org.tunelad.tune.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Where a page of Tunes ends: the sort key (lower-cased name, id) of its last Tune. Handed to clients as an opaque
 * string, so the way Tunes are paged can change.
 */
record TuneCursor(String name, String id) {

	private static final String INVALID = "Not a valid cursor";
	private static final String SEPARATOR = "\u0000";

	String encode() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((name + SEPARATOR + id).getBytes(StandardCharsets.UTF_8));
	}

	static TuneCursor decode(String cursor) {
		try {
			var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEPARATOR, -1);
			if (parts.length != 2 || parts[1].isEmpty()) {
				throw new BadRequestException(INVALID);
			}
			return new TuneCursor(parts[0], parts[1]);
		} catch (IllegalArgumentException e) {
			throw new BadRequestException(INVALID);
		}
	}
}
