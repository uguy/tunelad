package org.tunelad.explore.internal;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** The generated system prompt and its version, the hash of its text: a new prompt never serves programs cached for the old one. */
record Prompt(String text, String version) {

	static final String RESOURCE = "explore/prompt.txt";

	static Prompt of(String text) {
		try {
			var digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return new Prompt(text, HexFormat.of().formatHex(digest, 0, 8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	static Prompt load() {
		try (var in = new ClassPathResource(RESOURCE).getInputStream()) {
			return of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new UncheckedIOException("Missing " + RESOURCE, e);
		}
	}
}
