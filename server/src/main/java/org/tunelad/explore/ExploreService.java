package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/** What other modules and the web layer may ask of Explore. */
public interface ExploreService {

	/** The Dashboards, in a stable order. */
	Flux<DashboardSummary> dashboards();

	/**
	 * The Dashboard with this id, its layout resolved with the figures it shows; empty when there is none. The Account is
	 * the one whose private lists a figure could count: no Dashboard does yet.
	 */
	Mono<DashboardDTO> dashboard(AccountRef account, String id);

	/**
	 * Runs the named query with arguments given as raw text: one object per row keyed by column name, plus {@code href}
	 * when the row stands for something that has a page. Errors with a bad request for an invalid argument, not found
	 * for an unknown query and too many requests over the Account's limit.
	 */
	Mono<List<Map<String, Object>>> query(AccountRef account, String name, Map<String, String> parameters);
}
