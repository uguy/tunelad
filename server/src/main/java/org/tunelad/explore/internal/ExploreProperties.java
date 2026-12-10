package org.tunelad.explore.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.tunelad.infrastructure.LimitPolicy;

import java.time.Duration;

/**
 * @param enabled whether the Explore resources exist at all: off, {@code /api/explore/**} answers 404
 * @param queryRateLimit the per-Account limit on the queries endpoint
 * @param assistant the opt-in model-backed assistant
 */
@ConfigurationProperties("tunelad.explore")
public record ExploreProperties(@DefaultValue("false") boolean enabled,
		@DefaultValue QueryRateLimit queryRateLimit, @DefaultValue Assistant assistant) {

	/**
	 * @param enabled whether Questions are accepted, on top of {@code tunelad.explore.enabled}
	 * @param endpoint an OpenAI-compatible base URL, {@code /v1} included
	 * @param model the model name sent along; blank for a server that serves one model
	 * @param maxTokens the cap on one generation
	 * @param timeout the cap on one generation's duration, so a stuck endpoint ends the Question as failed
	 * @param concurrency how many Questions answer at once across all instances, which protects the model endpoint
	 * @param rateLimit the per-Account limit on Questions
	 * @param questionTtl how long a Question is kept in the store after its last change
	 * @param leaseTtl how long a running Question holds its slot without renewing it; a dead worker frees it after that
	 * @param cacheTtl how long a generated program is served again for the same Question and prompt
	 * @param visibilityTimeout how long a delivery may go without a sign of life before it is given to another worker
	 */
	public record Assistant(@DefaultValue("false") boolean enabled,
			@DefaultValue("http://localhost:8100/v1") String endpoint, @DefaultValue("") String model,
			@DefaultValue("2000") int maxTokens, @DefaultValue("0.2") double temperature,
			@DefaultValue("2m") Duration timeout, @DefaultValue("1") int concurrency,
			@DefaultValue RateLimit rateLimit, @DefaultValue("1h") Duration questionTtl,
			@DefaultValue("30s") Duration leaseTtl, @DefaultValue("30s") Duration visibilityTimeout, @DefaultValue("24h") Duration cacheTtl) {

		/** A burst of {@code capacity} Questions, then {@code refillTokens} more every {@code refillPeriod}. */
		public record RateLimit(@DefaultValue("10") long capacity, @DefaultValue("10") long refillTokens,
				@DefaultValue("1h") Duration refillPeriod) {

			LimitPolicy policy() {
				return new LimitPolicy(capacity, refillTokens, refillPeriod);
			}
		}
	}

	/** A burst of {@code capacity} queries, then {@code refillTokens} more every {@code refillPeriod}. */
	public record QueryRateLimit(@DefaultValue("120") long capacity, @DefaultValue("60") long refillTokens,
			@DefaultValue("1m") Duration refillPeriod) {

		LimitPolicy policy() {
			return new LimitPolicy(capacity, refillTokens, refillPeriod);
		}
	}
}
