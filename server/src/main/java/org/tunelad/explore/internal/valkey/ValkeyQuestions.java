package org.tunelad.explore.internal.valkey;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.tunelad.explore.internal.Question;
import org.tunelad.explore.internal.Questions;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

/** Questions as JSON under {@code tunelad:explore:question:<id>}, each with a time to live. */
public class ValkeyQuestions implements Questions {

	static final String KEY_PREFIX = "tunelad:explore:question:";

	/** The write is refused when the stored Question is cancelled, unless it is the cancelled version itself. */
	private static final DefaultRedisScript<Long> SAVE_UNLESS_CANCELLED = new DefaultRedisScript<>("""
			local current = redis.call('GET', KEYS[1])
			if current and cjson.decode(current)['state'] == 'CANCELLED' then return 0 end
			redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
			return 1
			""", Long.class);

	private final ReactiveStringRedisTemplate template;
	private final JsonMapper json;
	private final Duration ttl;

	public ValkeyQuestions(ReactiveStringRedisTemplate template, JsonMapper json, Duration ttl) {
		this.template = template;
		this.json = json;
		this.ttl = ttl;
	}

	@Override
	public Mono<Void> save(Question question) {
		return ValkeyCalls.guard(Mono.fromCallable(() -> json.writeValueAsString(question))
				.flatMap(value -> template.opsForValue().set(key(question.id()), value, ttl))
				.then());
	}

	@Override
	public Mono<Question> find(String id) {
		return ValkeyCalls.guard(template.opsForValue().get(key(id)))
				.map(value -> json.readValue(value, Question.class));
	}

	@Override
	public Mono<Boolean> saveUnlessCancelled(Question question) {
		return ValkeyCalls.guard(Mono.fromCallable(() -> json.writeValueAsString(question))
				.flatMapMany(value -> template.execute(SAVE_UNLESS_CANCELLED, List.of(key(question.id())),
						List.of(value, Long.toString(ttl.toMillis()))))
				.next()
				.map(stored -> stored == 1L));
	}

	private static String key(String id) {
		return KEY_PREFIX + id;
	}
}
