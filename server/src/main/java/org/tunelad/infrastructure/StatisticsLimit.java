package org.tunelad.infrastructure;

/** The size of a statistics answer: callers may ask for any number, the answer stays small and cheap. */
public final class StatisticsLimit {

	public static final int MAX = 50;

	private StatisticsLimit() {
	}

	/** The limit as asked, but at least 1 and at most {@value #MAX}. */
	public static int clamp(int requested) {
		return Math.max(1, Math.min(MAX, requested));
	}
}
