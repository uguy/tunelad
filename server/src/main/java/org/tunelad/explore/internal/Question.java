package org.tunelad.explore.internal;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * A Question as the store keeps it.
 *
 * @param owner the id of the Account that asked; only it may read the Question
 * @param repairOf the Question whose program this one repairs, when it is a repair
 * @param program the OpenUI Lang program, once answered
 * @param repaired whether a repair of this Question was already asked: there is at most one
 * @param errors the parser's errors a repair carries, already within their caps
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Question(String id, String owner, String text, QuestionState state, Instant createdAt, String repairOf,
		String program, boolean repaired, List<String> errors) {

	public Question(String id, String owner, String text, QuestionState state, Instant createdAt, String repairOf,
			String program) {
		this(id, owner, text, state, createdAt, repairOf, program, false, null);
	}

	public static Question queued(String id, String owner, String text, Instant createdAt, String repairOf) {
		return new Question(id, owner, text, QuestionState.QUEUED, createdAt, repairOf, null);
	}

	public static Question repair(String id, String owner, String text, Instant createdAt, String repairOf,
			List<String> errors) {
		return new Question(id, owner, text, QuestionState.QUEUED, createdAt, repairOf, null, false, errors);
	}

	public Question with(QuestionState next) {
		return new Question(id, owner, text, next, createdAt, repairOf, program, repaired, errors);
	}

	public Question answered(String written) {
		return new Question(id, owner, text, QuestionState.ANSWERED, createdAt, repairOf, written, repaired, errors);
	}

	public Question markRepaired() {
		return new Question(id, owner, text, state, createdAt, repairOf, program, true, errors);
	}

	public boolean isRepair() {
		return repairOf != null;
	}
}
