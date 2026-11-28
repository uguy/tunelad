package org.tunelad.playlist.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/**
 * Where a page of playlists ends: the sort key (last change time, id) of its last playlist. Handed to clients as an
 * opaque string, so the way playlists are paged can change.
 */
record PlaylistCursor(Instant updatedAt, String id) {

	private static final String INVALID = "Not a valid cursor";
	private static final String SEPARATOR = "\u0000";

	String encode() {
		return Base64.getUrlEncoder().withoutPadding().encodeToString((updatedAt + SEPARATOR + id).getBytes(StandardCharsets.UTF_8));
	}

	static PlaylistCursor decode(String cursor) {
		try {
			var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEPARATOR, -1);
			if (parts.length != 2 || parts[1].isEmpty()) {
				throw new BadRequestException(INVALID);
			}
			return new PlaylistCursor(Instant.parse(parts[0]), parts[1]);
		} catch (IllegalArgumentException | DateTimeParseException e) {
			throw new BadRequestException(INVALID);
		}
	}
}
