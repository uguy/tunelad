package org.tunelad.explore.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.tunelad.infrastructure.LimitPolicy;

import java.time.Duration;

/**
 * @param enabled whether the Explore resources exist at all: off, {@code /api/explore/**} answers 404
 * @param queryRateLimit the per-Account limit on the queries endpoint
 */
@ConfigurationProperties("tunelad.explore")
public record ExploreProperties(@DefaultValue("false") boolean enabled,
		@DefaultValue QueryRateLimit queryRateLimit) {

	/** A burst of {@code capacity} queries, then {@code refillTokens} more every {@code refillPeriod}. */
	public record QueryRateLimit(@DefaultValue("120") long capacity, @DefaultValue("60") long refillTokens,
			@DefaultValue("1m") Duration refillPeriod) {

		LimitPolicy policy() {
			return new LimitPolicy(capacity, refillTokens, refillPeriod);
		}
	}
}
