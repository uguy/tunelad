package org.tunelad.explore.internal.valkey;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.tunelad.RedisContainerDefinition;
import org.tunelad.explore.internal.ProgramCacheKey;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The program cache against the shared Valkey container, without the Spring application. */
class ValkeyProgramCacheIT {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String PROGRAM = "root = Stack([])\n// \"quoted\"";

	private static GenericContainer<?> valkey;
	private static LettuceConnectionFactory connections;
	private static ReactiveStringRedisTemplate template;

	@BeforeAll
	static void connect() {
		valkey = new RedisContainerDefinition().valkeyContainer();
		valkey.start();
		connections = new LettuceConnectionFactory(valkey.getHost(), valkey.getMappedPort(RedisContainerDefinition.PORT));
		connections.afterPropertiesSet();
		template = new ReactiveStringRedisTemplate(connections);
	}

	@AfterAll
	static void disconnect() {
		connections.destroy();
	}

	private static ProgramCacheKey key(String version) {
		return ProgramCacheKey.of("Top Tunes " + UUID.randomUUID(), version);
	}

	private static ValkeyProgramCache cache() {
		return new ValkeyProgramCache(template, JSON, Duration.ofHours(24));
	}

	@Test
	void a_repeat_is_served_from_the_cache_as_json_with_a_ttl() {
		var cache = cache();
		var key = key("v1");

		StepVerifier.create(cache.get(key)).verifyComplete();
		StepVerifier.create(cache.put(key, PROGRAM).then(cache.get(key))).expectNext(PROGRAM).verifyComplete();

		var redisKey = ValkeyProgramCache.KEY_PREFIX + key.hash();
		assertThat(template.opsForValue().get(redisKey).block()).startsWith("\"").isEqualTo(JSON.writeValueAsString(PROGRAM));
		var ttl = template.getExpire(redisKey).block();
		assertThat(ttl).isPositive().isLessThanOrEqualTo(Duration.ofHours(24));
	}

	@Test
	void another_prompt_version_misses() {
		var cache = cache();
		var text = "Top Tunes " + UUID.randomUUID();

		StepVerifier.create(cache.put(ProgramCacheKey.of(text, "v1"), PROGRAM)
				.then(cache.get(ProgramCacheKey.of("  " + text.toUpperCase() + " ", "v1"))))
				.expectNext(PROGRAM).verifyComplete();
		StepVerifier.create(cache.get(ProgramCacheKey.of(text, "v2"))).verifyComplete();
	}

	@Test
	void an_eviction_removes_the_entry() {
		var cache = cache();
		var key = key("v1");

		StepVerifier.create(cache.put(key, PROGRAM).then(cache.evict(key)).then(cache.get(key))).verifyComplete();
	}

	@Test
	void an_unreachable_valkey_skips_the_cache() throws IOException {
		int unused;
		try (var socket = new ServerSocket(0)) {
			unused = socket.getLocalPort();
		}
		var down = new LettuceConnectionFactory("localhost", unused);
		down.afterPropertiesSet();
		try {
			var cache = new ValkeyProgramCache(new ReactiveStringRedisTemplate(down), JSON, Duration.ofHours(1),
					Duration.ofSeconds(2));
			var key = key("v1");

			StepVerifier.create(cache.get(key)).verifyComplete();
			StepVerifier.create(cache.put(key, PROGRAM)).verifyComplete();
			StepVerifier.create(cache.evict(key)).verifyComplete();
		} finally {
			down.destroy();
		}
	}
}
