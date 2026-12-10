package org.tunelad.explore.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import org.tunelad.explore.internal.openai.OpenAiModelClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.tunelad.explore.internal.valkey.ValkeyConcurrencyGate;
import org.tunelad.explore.internal.valkey.ValkeyProgramCache;
import org.tunelad.explore.internal.valkey.ValkeyQuestionChannel;
import org.tunelad.explore.internal.valkey.ValkeyQuestionQueue;
import org.tunelad.explore.internal.valkey.ValkeyQuestions;
import org.tunelad.infrastructure.RateLimits;
import tools.jackson.databind.json.JsonMapper;

/** The Valkey-backed parts of the assistant, only there when the assistant is enabled. */
@Configuration
@ConditionalOnProperty(prefix = "tunelad.explore", name = { "enabled", "assistant.enabled" }, havingValue = "true")
class AssistantConfig {

	@Bean
	Questions questions(ReactiveStringRedisTemplate template, JsonMapper json, ExploreProperties properties) {
		return new ValkeyQuestions(template, json, properties.assistant().questionTtl());
	}

	@Bean
	QuestionQueue questionQueue(ReactiveStringRedisTemplate template, ExploreProperties properties) {
		return new ValkeyQuestionQueue(template, properties.assistant().visibilityTimeout());
	}

	@Bean
	ConcurrencyGate concurrencyGate(ReactiveStringRedisTemplate template, ExploreProperties properties) {
		return new ValkeyConcurrencyGate(template, properties.assistant().concurrency(),
				properties.assistant().leaseTtl());
	}

	@Bean
	QuestionChannel questionChannel(ReactiveStringRedisTemplate template, ReactiveRedisConnectionFactory connections,
			JsonMapper json) {
		return new ValkeyQuestionChannel(template, connections, json);
	}

	@Bean
	QuestionLimiter questionLimiter(RateLimits limits, ExploreProperties properties) {
		return new QuestionLimiter(limits, properties.assistant().rateLimit().policy());
	}

	@Bean
	ProgramCache programCache(ReactiveStringRedisTemplate template, JsonMapper json, ExploreProperties properties) {
		return new ValkeyProgramCache(template, json, properties.assistant().cacheTtl());
	}

	@Bean
	Prompt prompt() {
		return Prompt.load();
	}

	@Bean
	ProgramCaches programCaches(ProgramCache cache, Prompt prompt) {
		return new ProgramCaches(cache, prompt.version());
	}

	@Bean
	ModelClient modelClient(WebClient.Builder builder, ExploreProperties properties) {
		var assistant = properties.assistant();
		return new OpenAiModelClient(builder, assistant.endpoint(), assistant.model(), assistant.maxTokens(),
				assistant.temperature(), assistant.timeout());
	}

	@Bean
	QuestionService questionService(Questions questions, QuestionQueue queue, QuestionChannel channel,
			QuestionLimiter limiter, ProgramCaches caches) {
		return new QuestionService(questions, queue, channel, limiter, caches, Clock.systemUTC(), Duration.ofSeconds(5));
	}

	/** A heartbeat well inside both the lease and the visibility timeout, so one missed beat does not lose either. */
	@Bean(initMethod = "start", destroyMethod = "stop")
	QuestionWorker questionWorker(Questions questions, QuestionQueue queue, ConcurrencyGate gate,
			QuestionChannel channel, ModelClient model, ProgramCaches caches, Prompt prompt,
			ExploreProperties properties) {
		var assistant = properties.assistant();
		var heartbeat = assistant.leaseTtl().compareTo(assistant.visibilityTimeout()) < 0 ? assistant.leaseTtl()
				: assistant.visibilityTimeout();
		return new QuestionWorker(questions, queue, gate, channel, model, caches, prompt,
				Math.max(1, assistant.concurrency()), Duration.ofMillis(500), heartbeat.dividedBy(3),
				Duration.ofSeconds(1));
	}
}
