package org.tunelad.explore.internal;

import org.tunelad.infrastructure.BadRequestException;

import java.util.List;
import java.util.Map;

/** A declared argument of a query: an integer within bounds or one of a few words, never free text. */
public record Arg(String name, int min, int max, List<String> choices) {

	public static Arg integer(String name, int min, int max) {
		return new Arg(name, min, max, List.of());
	}

	public static Arg choice(String name, List<String> choices) {
		return new Arg(name, 0, 0, choices);
	}

	private boolean isInteger() {
		return choices.isEmpty();
	}

	/** Rejects what the declaration does not allow. */
	void check(Object value) {
		if (isInteger()) {
			if (!(value instanceof Integer || value instanceof Long || value instanceof Short) || ((Number) value).longValue() < min || ((Number) value).longValue() > max) {
				throw new BadRequestException("Argument " + name + " must be an integer from " + min + " to " + max);
			}
		} else if (!(value instanceof String text) || !choices.contains(text)) {
			throw new BadRequestException("Argument " + name + " must be one of " + choices);
		}
	}

	/** Rejects arguments that are not declared or are invalid. */
	public static void validate(List<Arg> declared, Map<String, Object> args) {
		for (var entry : args.entrySet()) {
			declared.stream().filter(arg -> arg.name.equals(entry.getKey())).findFirst()
					.orElseThrow(() -> new BadRequestException("Unknown argument " + entry.getKey()))
					.check(entry.getValue());
		}
	}

	static int number(Map<String, Object> args, String name, int fallback) {
		return args.get(name) instanceof Number number ? number.intValue() : fallback;
	}

	static String text(Map<String, Object> args, String name, String fallback) {
		return args.get(name) instanceof String text ? text : fallback;
	}
}
