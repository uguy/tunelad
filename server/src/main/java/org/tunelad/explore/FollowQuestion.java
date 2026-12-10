package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Flux;

/**
 * Inbound port: the events of an Account's own Question. The stored state comes first, so that a late follower sees
 * where the Question is (or its whole answer), then what happens next; the flux completes after a final event. Errors
 * with not found for an unknown or someone else's Question.
 */
public interface FollowQuestion {

	Flux<QuestionEvent> follow(AccountRef account, String id);
}
