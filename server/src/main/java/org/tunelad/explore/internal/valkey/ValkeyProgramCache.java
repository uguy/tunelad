package org.tunelad.explore.internal.valkey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.tunelad.explore.internal.ProgramCache;
import org.tunelad.explore.internal.ProgramCacheKey;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

/** Programs as JSON strings under {@code tunelad:explore:program:<hash>}, each with a time to live. */
public class ValkeyProgramCache implements ProgramCache {

	static final String KEY_PREFIX = "tunelad:explore:program:";

	private static final Logger log = LoggerFactory.getLogger(ValkeyProgramCache.class);

	private final ReactiveStringRedisTemplate template;
	private final JsonMapper json;
	private final Duration ttl;
	private final Duration timeout;

	public ValkeyProgramCache(ReactiveStringRedisTemplate template, JsonMapper json, Duration ttl) {
		this(template, json, ttl, ValkeyCalls.TIMEOUT);
	}

	ValkeyProgramCache(ReactiveStringRedisTemplate template, JsonMapper json, Duration ttl, Duration timeout) {
		this.template = template;
		this.json = json;
		this.ttl = ttl;
		this.timeout = timeout;
	}

	@Override
	public Mono<String> get(ProgramCacheKey key) {
		return skipped(template.opsForValue().get(KEY_PREFIX + key.hash()).map(value -> json.readValue(value, String.class)),
				"read");
	}

	@Override
	public Mono<Void> put(ProgramCacheKey key, String program) {
		return skipped(Mono.fromCallable(() -> json.writeValueAsString(program))
				.flatMap(value -> template.opsForValue().set(KEY_PREFIX + key.hash(), value, ttl)).then(), "write");
	}

	@Override
	public Mono<Void> evict(ProgramCacheKey key) {
		return skipped(template.delete(KEY_PREFIX + key.hash()).then(), "eviction");
	}

	private <T> Mono<T> skipped(Mono<T> call, String what) {
		return call.timeout(timeout).onErrorResume(error -> {
			log.warn("Program cache {} skipped: {}", what, error.toString());
			return Mono.empty();
		});
	}
}
