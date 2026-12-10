package org.tunelad.explore.internal;

import org.tunelad.explore.AskQuestionCommand;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;

import java.util.List;

/** What may be asked: plain rules, with no store and no HTTP, so that a unit test covers them. */
final class QuestionRules {

	static final int MAX_TEXT = 500;

	private QuestionRules() {
	}

	/** A Question as it is kept: the text trimmed, the errors of a repair checked against their caps. */
	record Asked(String text, String repairOf, List<String> errors) {

		boolean isRepair() {
			return repairOf != null;
		}
	}

	/** Errors with a bad request for a blank or too long text, errors without a repair, or errors over their caps. */
	static Asked validate(AskQuestionCommand command) {
		var text = command.text() == null ? "" : command.text().strip();
		if (text.isEmpty() || text.length() > MAX_TEXT) {
			throw new BadRequestException("A Question has 1 to " + MAX_TEXT + " characters");
		}
		var repairOf = command.repairOf() == null || command.repairOf().isBlank() ? null : command.repairOf();
		var errors = command.errors() == null ? List.<String>of() : command.errors();
		if (repairOf == null && !errors.isEmpty()) {
			throw new BadRequestException("Errors only go with a repair");
		}
		if (errors.size() > ModelMessages.MAX_ERRORS
				|| errors.stream().anyMatch(e -> e == null || e.length() > ModelMessages.MAX_ERROR_LENGTH)) {
			throw new BadRequestException("A repair carries at most " + ModelMessages.MAX_ERRORS + " errors of "
					+ ModelMessages.MAX_ERROR_LENGTH + " characters");
		}
		return new Asked(text, repairOf, List.copyOf(errors));
	}

	/**
	 * Only an answered, first-round Question of the Account can be repaired, once: not found for anyone else's, so that
	 * its existence is not revealed, and a bad request otherwise.
	 */
	static void checkRepairable(Question repaired, String ownerId) {
		if (!repaired.owner().equals(ownerId)) {
			throw new NotFoundException();
		}
		if (repaired.state() != QuestionState.ANSWERED || repaired.isRepair() || repaired.repaired()) {
			throw new BadRequestException("Only an answered Question can be repaired, and only once");
		}
	}
}
