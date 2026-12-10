package org.tunelad.explore;

/**
 * One step in the life of a Question, for the stream of its events.
 *
 * @param type {@code progress} (the {@code position} while queued, 0 once answering), {@code text} (a delta of the
 *             program), or one of the final {@code answered} (the whole {@code text}), {@code failed} (a message) and
 *             {@code cancelled}
 */
public record QuestionEvent(String type, Long position, String text) {

	public static QuestionEvent progress(long position) {
		return new QuestionEvent("progress", position, null);
	}

	public static QuestionEvent text(String delta) {
		return new QuestionEvent("text", null, delta);
	}

	public static QuestionEvent answered(String program) {
		return new QuestionEvent("answered", null, program);
	}

	public static QuestionEvent failed(String message) {
		return new QuestionEvent("failed", null, message);
	}

	public static QuestionEvent cancelled() {
		return new QuestionEvent("cancelled", null, null);
	}

	public boolean isFinal() {
		return !type.equals("progress") && !type.equals("text");
	}
}
