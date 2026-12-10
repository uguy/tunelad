package org.tunelad.explore.internal;

/** One turn sent to the model; the role is {@code system}, {@code user} or {@code assistant}. */
public record ModelMessage(String role, String content) {

	public static ModelMessage system(String content) {
		return new ModelMessage("system", content);
	}

	public static ModelMessage user(String content) {
		return new ModelMessage("user", content);
	}

	public static ModelMessage assistant(String content) {
		return new ModelMessage("assistant", content);
	}
}
