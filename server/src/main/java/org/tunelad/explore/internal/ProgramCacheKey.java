package org.tunelad.explore.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Identifies a cached program by what the model was asked and with which prompt, and by nothing else: the catalogue
 * never enters the key, because a program is not data.
 *
 * @param hash SHA-256 of the normalised text and the prompt version, in hexadecimal
 */
public record ProgramCacheKey(String hash) {

	public static ProgramCacheKey of(String text, String promptVersion) {
		var input = normalise(text) + '\0' + promptVersion;
		try {
			var digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
			return new ProgramCacheKey(HexFormat.of().formatHex(digest));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Spacing and case do not change a Question. */
	static String normalise(String text) {
		return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}
}
