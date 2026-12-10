package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Mono;

/** Inbound port: an Account reads its own Question; empty for an unknown or expired id and for someone else's. */
public interface ReadQuestion {

	Mono<QuestionDTO> read(AccountRef account, String id);
}
