package org.tunelad.explore.internal.valkey;

import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.tunelad.explore.internal.QuestionQueue;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * A Valkey Stream with one consumer group. {@code next} is one script: it creates the group if needed, takes over a
 * pending entry that went {@code visibilityTimeout} without a sign of life ({@code XAUTOCLAIM}), else reads the next new
 * entry ({@code XREADGROUP}, never blocking, so it cannot hold a shared connection). Acknowledged entries are deleted,
 * which keeps the stream as long as the queue and the position a simple count.
 */
public class ValkeyQuestionQueue implements QuestionQueue {

	static final String STREAM = "tunelad:explore:queue";
	static final String GROUP = "explore";
	private static final String FIELD = "question";

	private static final DefaultRedisScript<String> NEXT = new DefaultRedisScript<>("""
			pcall(redis.call, 'XGROUP', 'CREATE', KEYS[1], ARGV[1], '0', 'MKSTREAM')
			local claimed = redis.call('XAUTOCLAIM', KEYS[1], ARGV[1], ARGV[2], ARGV[3], '0-0', 'COUNT', 1)
			local entries = claimed[2]
			if #entries > 0 then
			  return entries[1][1] .. '|' .. entries[1][2][2] .. '|1'
			end
			local read = redis.call('XREADGROUP', 'GROUP', ARGV[1], ARGV[2], 'COUNT', 1, 'STREAMS', KEYS[1], '>')
			if read and #read > 0 then
			  local entry = read[1][2][1]
			  return entry[1] .. '|' .. entry[2][2] .. '|0'
			end
			return ''
			""", String.class);

	private static final DefaultRedisScript<Long> KEEP_ALIVE = new DefaultRedisScript<>("""
			redis.call('XCLAIM', KEYS[1], ARGV[1], ARGV[2], 0, ARGV[3])
			return 1
			""", Long.class);

	private static final DefaultRedisScript<Long> ACKNOWLEDGE = new DefaultRedisScript<>("""
			redis.call('XACK', KEYS[1], ARGV[1], ARGV[2])
			redis.call('XDEL', KEYS[1], ARGV[2])
			return 1
			""", Long.class);

	/** Counts the entries after the group's last delivered one, up to the Question's: those are what waits. */
	private static final DefaultRedisScript<Long> POSITION = new DefaultRedisScript<>("""
			local last = '0-0'
			local ok, groups = pcall(redis.call, 'XINFO', 'GROUPS', KEYS[1])
			if ok then
			  for _, group in ipairs(groups) do
			    local fields = {}
			    for i = 1, #group, 2 do fields[group[i]] = group[i + 1] end
			    if fields['name'] == ARGV[1] then last = fields['last-delivered-id'] end
			  end
			end
			local entries = redis.call('XRANGE', KEYS[1], '(' .. last, '+')
			for rank, entry in ipairs(entries) do
			  if entry[2][2] == ARGV[2] then return rank end
			end
			return 0
			""", Long.class);

	private final ReactiveStringRedisTemplate template;
	private final Duration visibilityTimeout;

	public ValkeyQuestionQueue(ReactiveStringRedisTemplate template, Duration visibilityTimeout) {
		this.template = template;
		this.visibilityTimeout = visibilityTimeout;
	}

	@Override
	public Mono<Void> enqueue(String questionId) {
		return ValkeyCalls.guard(template.opsForStream()
				.add(StreamRecords.string(Map.of(FIELD, questionId)).withStreamKey(STREAM))
				.then());
	}

	@Override
	public Mono<Delivery> next(String consumer) {
		return ValkeyCalls.guard(template.execute(NEXT, List.of(STREAM),
						List.of(GROUP, consumer, Long.toString(visibilityTimeout.toMillis())))
				.next())
				.filter(found -> !found.isEmpty())
				.map(found -> {
					var parts = found.split("\\|");
					return new Delivery(parts[0], parts[1], "1".equals(parts[2]));
				});
	}

	@Override
	public Mono<Void> keepAlive(String consumer, Delivery delivery) {
		return ValkeyCalls.guard(template.execute(KEEP_ALIVE, List.of(STREAM),
				List.of(GROUP, consumer, delivery.entryId())).then());
	}

	@Override
	public Mono<Void> acknowledge(Delivery delivery) {
		return ValkeyCalls.guard(template.execute(ACKNOWLEDGE, List.of(STREAM), List.of(GROUP, delivery.entryId()))
				.then());
	}

	@Override
	public Mono<Position> position(String questionId) {
		return ValkeyCalls.guard(template.execute(POSITION, List.of(STREAM), List.of(GROUP, questionId)).next())
				.filter(Position::isWaiting)
				.map(Position::new);
	}
}
