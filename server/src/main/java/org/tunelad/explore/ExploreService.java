package org.tunelad.explore;

import org.tunelad.account.AccountRef;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** What other modules and the web layer may ask of Explore. */
public interface ExploreService {

	/** The Dashboards, in a stable order. */
	Flux<DashboardSummary> dashboards();

	/**
	 * The Dashboard with this id, its layout resolved with the figures it shows; empty when there is none. The Account is
	 * the one whose private lists a figure could count: no Dashboard does yet.
	 */
	Mono<DashboardDTO> dashboard(AccountRef account, String id);
}
