package org.tunelad.search.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/**
 * Where a page of search results ends, handed to clients as an opaque string. A ranked list is addressed by offset;
 * the list of every Track (blank query) by the sort key of its last Track. The cursor says which kind it is, so one
 * sent to the other kind of list is refused.
 */
sealed interface SearchCursor {

	String INVALID = "Not a valid cursor";
	String SEPARATOR = "\u0000";

	/** The number of results before the next page. */
	record Offset(int offset) implements SearchCursor {
		@Override
		public String encode() {
			return base64("o" + SEPARATOR + offset);
		}
	}

	/** The (creation time, id) of the last Track of the page. */
	record Keyset(Instant createdAt, String id) implements SearchCursor {
		@Override
		public String encode() {
			return base64("k" + SEPARATOR + createdAt + SEPARATOR + id);
		}
	}

	String encode();

	static String base64(String text) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	/** The cursor of a ranked list, or null for the first page. Fails with 400 when it is not an offset cursor. */
	static Offset decodeOffset(String cursor) {
		return decode(cursor) instanceof Offset offset ? offset : invalid();
	}

	/** The cursor of the list of every Track, or null for the first page. Fails with 400 when it is not a keyset cursor. */
	static Keyset decodeKeyset(String cursor) {
		return decode(cursor) instanceof Keyset keyset ? keyset : invalid();
	}

	private static <T> T invalid() {
		throw new BadRequestException(INVALID);
	}

	private static SearchCursor decode(String cursor) {
		try {
			var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(SEPARATOR, -1);
			if (parts.length == 2 && parts[0].equals("o")) {
				var offset = Integer.parseInt(parts[1]);
				if (offset > 0) {
					return new Offset(offset);
				}
			} else if (parts.length == 3 && parts[0].equals("k") && !parts[2].isEmpty()) {
				return new Keyset(Instant.parse(parts[1]), parts[2]);
			}
		} catch (IllegalArgumentException | DateTimeParseException ignored) {
			// not issued here
		}
		throw new BadRequestException(INVALID);
	}
}
