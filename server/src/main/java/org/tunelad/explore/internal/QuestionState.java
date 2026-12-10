package org.tunelad.explore.internal;

/** Where a Question is in its life; the last four are final. */
public enum QuestionState {
	QUEUED, RUNNING, ANSWERED, FAILED, CANCELLED;

	public boolean isFinal() {
		return this != QUEUED && this != RUNNING;
	}
}
