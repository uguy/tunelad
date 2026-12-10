package org.tunelad.explore.internal.valkey;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.tunelad.explore.internal.ConcurrencyGate;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

/**
 * Leases in a sorted set scored by their expiry (the global semaphore) and one key per Account holding the running
 * Question's id with the same expiry. Each operation is one script, so that two instances never both see a free slot,
 * and the clock is the server's, so that instances do not need to agree on the time.
 */
public class ValkeyConcurrencyGate implements ConcurrencyGate {

	static final String LEASES = "tunelad:explore:running";
	static final String ACCOUNT_PREFIX = "tunelad:explore:running:account:";

	private static final DefaultRedisScript<Long> ACQUIRE = new DefaultRedisScript<>("""
			local time = redis.call('TIME')
			local now = time[1] * 1000 + math.floor(time[2] / 1000)
			redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
			local holder = redis.call('GET', KEYS[2])
			if holder and holder ~= ARGV[3] then return 1 end
			local held = redis.call('ZSCORE', KEYS[1], ARGV[3])
			if not held and redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 2 end
			redis.call('ZADD', KEYS[1], now + tonumber(ARGV[1]), ARGV[3])
			redis.call('SET', KEYS[2], ARGV[3], 'PX', ARGV[1])
			return 0
			""", Long.class);

	private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
			redis.call('ZREM', KEYS[1], ARGV[1])
			if redis.call('GET', KEYS[2]) == ARGV[1] then redis.call('DEL', KEYS[2]) end
			return 1
			""", Long.class);

	private final ReactiveStringRedisTemplate template;
	private final int limit;
	private final Duration leaseTtl;

	public ValkeyConcurrencyGate(ReactiveStringRedisTemplate template, int limit, Duration leaseTtl) {
		if (limit < 1) {
			throw new IllegalArgumentException("the concurrency must be at least 1");
		}
		this.template = template;
		this.limit = limit;
		this.leaseTtl = leaseTtl;
	}

	@Override
	public Mono<Outcome> tryAcquire(String owner, String questionId) {
		return lease(owner, questionId).map(code -> switch (code.intValue()) {
			case 0 -> Outcome.ACQUIRED;
			case 1 -> Outcome.ACCOUNT_BUSY;
			default -> Outcome.FULL;
		});
	}

	@Override
	public Mono<Boolean> renew(String owner, String questionId) {
		return lease(owner, questionId).map(code -> code == 0L);
	}

	@Override
	public Mono<Void> release(String owner, String questionId) {
		return ValkeyCalls.guard(template.execute(RELEASE, List.of(LEASES, ACCOUNT_PREFIX + owner),
				List.of(questionId)).then());
	}

	private Mono<Long> lease(String owner, String questionId) {
		return ValkeyCalls.guard(template.execute(ACQUIRE, List.of(LEASES, ACCOUNT_PREFIX + owner),
				List.of(Long.toString(leaseTtl.toMillis()), Integer.toString(limit), questionId)).next());
	}
}
