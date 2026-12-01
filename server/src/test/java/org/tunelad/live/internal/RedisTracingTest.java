package org.tunelad.live.internal;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.tunelad.infrastructure.observability.CollectedSpans;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The live channel in the traces: spans that name Valkey, an envelope that carries the trace, no content recorded. */
@Import(CollectedSpans.class)
class RedisTracingTest extends AbstractLiveTest {

    private static final String SECRET = "secret-id-that-must-not-leak";
    private static final String SUBJECT = "tunelad.library.track.indexed";

    @Autowired CollectedSpans collected;
    @Autowired LiveBus bus;

    @Test
    void publishing_and_receiving_are_spans_of_one_trace_naming_valkey() {
        bus.publish(SUBJECT, "{\"type\":\"track.indexed\",\"id\":\"" + SECRET + "\"}");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var published = named("live publish");
            var delivered = named("live deliver");
            assertThat(published.getKind()).isEqualTo(SpanKind.PRODUCER);
            assertThat(published.getAttributes().get(AttributeKey.stringKey("peer.service"))).isEqualTo("valkey");
            assertThat(delivered.getKind()).isEqualTo(SpanKind.CONSUMER);
            assertThat(delivered.getTraceId()).isEqualTo(published.getTraceId());
            assertThat(delivered.getParentSpanId()).isEqualTo(published.getSpanId());
        });
    }

    @Test
    void redis_commands_are_client_spans_without_keys_or_values() {
        bus.publish(SUBJECT, "{\"type\":\"track.indexed\",\"id\":\"" + SECRET + "\"}");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(collected.spans())
                .anySatisfy(span -> {
                    assertThat(span.getKind()).isEqualTo(SpanKind.CLIENT);
                    assertThat(span.getAttributes().get(AttributeKey.stringKey("db.system"))).isEqualTo("redis");
                    assertThat(span.getAttributes().get(AttributeKey.stringKey("peer.service"))).isEqualTo("valkey");
                }));
        assertThat(collected.spans()).allSatisfy(span -> {
            assertThat(span.getAttributes().toString()).doesNotContain(SECRET);
            assertThat(span.getName()).doesNotContain(SECRET);
        });
    }

    @Test
    void a_message_that_is_not_an_envelope_is_delivered_as_it_is() {
        var stream = follow(null);

        publishRaw(SUBJECT, "{\"type\":\"track.indexed\",\"id\":\"raw\"}");

        await().atMost(Duration.ofSeconds(10)).until(() ->
                stream.dataOf("track.indexed").contains("{\"type\":\"track.indexed\",\"id\":\"raw\"}"));
    }

    @Test
    void the_envelope_carries_the_trace_and_the_event() {
        var wire = new AtomicReference<String>();
        var listeners = new ReactiveRedisMessageListenerContainer(redisConnections);
        try {
            listeners.receiveLater(PatternTopic.of("tunelad.*"))
                    .flatMapMany(messages -> {
                        bus.publish(SUBJECT, "{\"type\":\"track.indexed\",\"id\":\"1\"}");
                        return messages;
                    })
                    .next().doOnNext(message -> wire.set(message.getMessage())).block(Duration.ofSeconds(10));
        } finally {
            listeners.destroy();
        }

        var tree = JsonMapper.shared().readTree(wire.get());
        assertThat(tree.path("traceparent").asString()).matches("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}");
        assertThat(tree.path("body").asString()).isEqualTo("{\"type\":\"track.indexed\",\"id\":\"1\"}");
    }

    private SpanData named(String name) {
        return collected.spans().stream().filter(span -> span.getName().equals(name)).reduce((first, last) -> last).orElseThrow();
    }
}
