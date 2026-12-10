package org.tunelad.explore.internal;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * A read-only question put to the statistics ports, by name and with declared arguments. It receives the calling Account
 * for queries over that Account's own private lists; none exists yet.
 */
public interface ExploreQuery {

	String name();

	/** The columns of every result, known before running so that layouts can be checked against them. */
	List<String> columns();

	List<Arg> arguments();

	/** Runs with arguments already validated; at most {@link org.tunelad.infrastructure.StatisticsLimit#MAX} rows. */
	Mono<QueryResult> run(AccountRef account, Map<String, Object> args);
}
