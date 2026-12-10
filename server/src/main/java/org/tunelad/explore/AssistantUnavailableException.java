package org.tunelad.explore;

/** The shared store behind the assistant (Valkey) did not answer; the web layer maps it to 503. */
public class AssistantUnavailableException extends RuntimeException {

	public AssistantUnavailableException(String message, Throwable cause) {
		super(message, cause);
	}
}
