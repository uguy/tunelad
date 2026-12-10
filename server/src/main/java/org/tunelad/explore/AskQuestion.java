package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Mono;

/**
 * Inbound port: an Account asks the assistant a Question. Errors with a bad request for a text or repair that breaks
 * the rules, not found for a repair of a Question the Account does not own, too many requests over its limit and
 * {@link AssistantUnavailableException} when the shared store does not answer.
 */
public interface AskQuestion {

	Mono<QuestionDTO> ask(AccountRef account, AskQuestionCommand command);
}
