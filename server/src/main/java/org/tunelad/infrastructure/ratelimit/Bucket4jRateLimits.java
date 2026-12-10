package org.tunelad.infrastructure.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TokensInheritanceStrategy;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.codec.ByteArrayCodec;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.LimitPolicy;
import org.tunelad.infrastructure.RateLimitUnavailableException;
import org.tunelad.infrastructure.RateLimits;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Token buckets in the shared Valkey through Bucket4j's async Lettuce proxy manager, so nothing blocks. Bucket4j needs
 * a byte-array connection that Spring Data Redis does not expose, hence a client of our own built from the same
 * {@code spring.data.redis.*} settings, connected on first use (the application starts without Valkey) and closed on
 * shutdown. The bucket state is Bucket4j's own binary format, not JDK serialization.
 */
@Component
class Bucket4jRateLimits implements RateLimits {

	static final String KEY_PREFIX = "tunelad:limit:";
	/** An idle bucket is full again after its refill time; it is kept this long beyond that, then expires. */
	private static final Duration KEEP_AFTER_REFILL = Duration.ofMinutes(1);
	private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(2);

	private final RedisClient client;
	private final Duration timeout;
	private final Mono<AsyncProxyManager<byte[]>> proxies;
	private final AtomicBoolean closed = new AtomicBoolean();

	@Autowired
	Bucket4jRateLimits(DataRedisConnectionDetails details, DataRedisProperties properties) {
		this(uri(details, properties), commandTimeout(properties));
	}

	Bucket4jRateLimits(RedisURI uri, Duration timeout) {
		this.timeout = timeout;
		this.client = RedisClient.create(uri);
		this.client.setOptions(io.lettuce.core.ClientOptions.builder()
				.socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
				.build());
		// Not cached on failure, so a Valkey that comes back is used again without a restart
		this.proxies = Mono.defer(() -> Mono.fromCompletionStage(client.connectAsync(ByteArrayCodec.INSTANCE, uri)))
				.map(connection -> Bucket4jLettuce.casBasedBuilder(connection)
						.expirationAfterWrite(ExpirationAfterWriteStrategy
								.basedOnTimeForRefillingBucketUpToMax(KEEP_AFTER_REFILL))
						.build().asAsync())
				.cache(_ -> Duration.ofDays(36_500), _ -> Duration.ZERO, () -> Duration.ZERO);
	}

	private static RedisURI uri(DataRedisConnectionDetails details, DataRedisProperties properties) {
		var standalone = details.getStandalone();
		var builder = RedisURI.builder()
				.withHost(standalone.getHost())
				.withPort(standalone.getPort())
				.withDatabase(standalone.getDatabase())
				.withSsl(details.getSslBundle() != null || properties.getSsl().isEnabled())
				.withTimeout(commandTimeout(properties));
		if (details.getPassword() != null) {
			var password = details.getPassword().toCharArray();
			if (details.getUsername() != null) {
				builder.withAuthentication(details.getUsername(), password);
			} else {
				builder.withPassword(password);
			}
		}
		return builder.build();
	}

	private static Duration commandTimeout(DataRedisProperties properties) {
		return properties.getTimeout() != null ? properties.getTimeout() : DEFAULT_TIMEOUT;
	}

	@Override
	public Mono<Decision> tryConsume(String key, LimitPolicy policy) {
		var bucketKey = (KEY_PREFIX + key).getBytes(StandardCharsets.UTF_8);
		var configuration = configuration(policy);
		return proxies
				.flatMap(manager -> Mono.fromCompletionStage(() -> manager.builder()
						.withImplicitConfigurationReplacement(1, TokensInheritanceStrategy.PROPORTIONALLY)
						.build(bucketKey, configuration)
						.tryConsumeAndReturnRemaining(1)))
				.map(Bucket4jRateLimits::toDecision)
				.timeout(timeout.multipliedBy(2))
				.onErrorMap(error -> !(error instanceof RateLimitUnavailableException),
						error -> new RateLimitUnavailableException("The rate limit store is unavailable", error));
	}

	/** Intervally: the whole {@code refillTokens} come back together at the end of each period. */
	static BucketConfiguration configuration(LimitPolicy policy) {
		return BucketConfiguration.builder()
				.addLimit(Bandwidth.builder()
						.capacity(policy.capacity())
						.refillIntervally(policy.refillTokens(), policy.refillPeriod())
						.build())
				.build();
	}

	static Decision toDecision(ConsumptionProbe probe) {
		return probe.isConsumed()
				? new Decision(true, Duration.ZERO)
				: new Decision(false, Duration.ofNanos(probe.getNanosToWaitForRefill()));
	}

	@PreDestroy
	void close() {
		if (closed.compareAndSet(false, true)) {
			client.shutdown(Duration.ZERO, Duration.ofSeconds(1));
		}
	}
}
