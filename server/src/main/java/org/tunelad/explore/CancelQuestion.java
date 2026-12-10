package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Mono;

/** Inbound port: an Account stops its queued or running Question; a finished one is left as it is. Empty when not its own. */
public interface CancelQuestion {

	Mono<QuestionDTO> cancel(AccountRef account, String id);
}
