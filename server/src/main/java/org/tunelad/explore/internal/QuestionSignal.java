package org.tunelad.explore.internal;

/**
 * What travels on the channel of a Question: best effort, no replay. A missed delta costs a progress line, since the
 * stored Question carries the whole program.
 *
 * @param value the position for {@code PROGRESS}, the text delta for {@code TEXT}, the whole program for {@code ANSWERED}, a message for
 * {@code FAILED}, empty for {@code CANCEL}
 */
public record QuestionSignal(Kind kind, String value) {

	public enum Kind {
		PROGRESS, TEXT, CANCEL, ANSWERED, FAILED
	}

	public static QuestionSignal cancel() {
		return new QuestionSignal(Kind.CANCEL, "");
	}

	public static QuestionSignal answered(String program) {
		return new QuestionSignal(Kind.ANSWERED, program);
	}

	public static QuestionSignal failed(String message) {
		return new QuestionSignal(Kind.FAILED, message);
	}

	public static QuestionSignal text(String delta) {
		return new QuestionSignal(Kind.TEXT, delta);
	}

	public static QuestionSignal progress(long position) {
		return new QuestionSignal(Kind.PROGRESS, Long.toString(position));
	}

	public boolean isCancel() {
		return kind == Kind.CANCEL;
	}
}
