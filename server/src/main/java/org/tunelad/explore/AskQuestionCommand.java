package org.tunelad.explore;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** What an Account asks, or, with {@code repairOf}, asks again about a program that did not parse. */
@Schema(description = "A Question, or the repair of an answered one")
public record AskQuestionCommand(
		@Schema(description = "The Question, 1 to 500 characters once trimmed") String text,
		@Schema(description = "The id of one of the Account's own answered Questions whose program the browser could not parse; one repair per Question") String repairOf,
		@Schema(description = "With repairOf, the parser's errors: at most 20 messages of at most 300 characters") List<String> errors) {
}
