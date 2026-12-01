package org.tunelad.live.internal;

import lombok.extern.slf4j.Slf4j;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor;
import io.micrometer.observation.transport.Kind;
import io.micrometer.observation.transport.ReceiverContext;
import io.micrometer.observation.transport.SenderContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Live events over Redis (Valkey) pub/sub: no persistence and no replay, which is what hints that clients refetch on
 * need.
 * <p>
 * The application starts without Redis and picks it up when it becomes reachable: a subscription that fails, or ends
 * because the connection was lost, is made again with a growing delay (5 seconds at most), without limit. Nothing is
 * buffered while Redis is away, because a stale hint is worth nothing. Publishing is fire-and-forget: it never blocks
 * and never fails the caller, and an event that cannot be sent is dropped.
 * <p>
 * The subscriptions follow the lifecycle of the application context, after the Redis connection factory starts and
 * before it stops: a context that is stopped and started again (a test context kept in the cache, say) subscribes
 * again on a connection of its own, instead of listening on one that was closed.
 * <p>
 * What travels on a channel is a small internal envelope, {@code {"traceparent": ..., "body": ...}}, in which the body is
 * the live event as the browsers get it. The publisher's span id rides in {@code traceparent} (W3C), so that the
 * delivery on another instance continues the trace of the publication. A message that is not an envelope (published
 * by something else, or by an older instance) is delivered as it is. Neither the envelope nor the spans record the
 * channel's content.
 */
@Slf4j
@Component
class RedisLiveBus implements LiveBus, SmartLifecycle {

    private record Pending(String subject, BiConsumer<String, String> handler) {
    }

    private static final Duration MAX_BACKOFF = Duration.ofSeconds(5);
    private static final Duration PUBLISH_TIMEOUT = Duration.ofSeconds(5);
    /** The callee, as the service graph names it: the same name as the compose service. */
    private static final String PEER = "valkey";
    private static final String TRACEPARENT = "traceparent";

    private final ReactiveStringRedisTemplate template;
    private final ReactiveRedisConnectionFactory connections;
    private final JsonMapper json;
    private final ObservationRegistry observations;
    private ReactiveRedisMessageListenerContainer listeners;
    private final List<Pending> pending = new CopyOnWriteArrayList<>();
    private Disposable.Composite subscriptions = Disposables.composite();
    private volatile boolean running;
    private final AtomicBoolean failing = new AtomicBoolean();
    private final AtomicBoolean listening = new AtomicBoolean(true);

    RedisLiveBus(ReactiveStringRedisTemplate template, ReactiveRedisConnectionFactory connections, JsonMapper json,
                 ObservationRegistry observations) {
        this.template = template;
        this.connections = connections;
        this.json = json;
        this.observations = observations;
    }

    @Override
    public void publish(String subject, String body) {
        // A producer span; its context is the one the envelope carries, and the one Redis's own span is a child of
        var context = new SenderContext<Map<String, String>>((carrier, key, value) -> {
            if (carrier != null) {
                carrier.put(key, value);
            }
        }, Kind.PRODUCER);
        var headers = new HashMap<String, String>();
        context.setCarrier(headers);
        context.setRemoteServiceName(PEER);
        var observation = Observation.createNotStarted("live.publish", () -> context, observations)
                .contextualName("live publish")
                .lowCardinalityKeyValue("messaging.system", "redis")
                .lowCardinalityKeyValue("messaging.operation", "publish")
                .start();
        Mono.fromCallable(() -> envelope(headers.get(TRACEPARENT), body))
                .flatMap(message -> template.convertAndSend(subject, message))
                .contextWrite(reactor -> reactor.put(ObservationThreadLocalAccessor.KEY, observation))
                .timeout(PUBLISH_TIMEOUT)
                .doOnError(observation::error)
                .doFinally(signal -> observation.stop())
                .subscribe(
                        receivers -> {
                            if (failing.compareAndSet(true, false)) {
                                log.info("Live events are flowing again");
                            }
                        },
                        e -> dropped(subject, e.toString()));
    }

    @Override
    public synchronized void subscribe(String subject, BiConsumer<String, String> handler) {
        var wanted = new Pending(subject, handler);
        pending.add(wanted);
        if (running) {
            listen(wanted);
        }
    }

    @Override
    public synchronized void start() {
        subscriptions = Disposables.composite();
        running = true;
        pending.forEach(this::listen);
    }

    @Override
    public synchronized void stop() {
        running = false;
        subscriptions.dispose();
        if (listeners != null) {
            listeners.destroy();
            listeners = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** After the connection factory, which has phase 0: it starts first and stops last. */
    @Override
    public int getPhase() {
        return 1;
    }

    private void listen(Pending wanted) {
        var topic = PatternTopic.of(wanted.subject());
        subscriptions.add(Flux.defer(() -> Mono.fromCallable(this::listeners)
                        .flatMap(container -> container.receiveLater(topic))
                        .doOnNext(messages -> restored())
                        .flatMapMany(messages -> messages))
                // The flux completes when the connection is lost, or errors when it cannot be made: subscribe again
                .repeatWhen(completions -> completions.delayElements(Duration.ofSeconds(1)))
                .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofMillis(200))
                        .maxBackoff(MAX_BACKOFF)
                        .transientErrors(true)
                        .doBeforeRetry(signal -> lost(signal.failure().toString())))
                .subscribe(message -> deliver(wanted.handler(), message.getChannel(), message.getMessage())));
    }

    /** The listener container connects as it is created, so it is made on the first attempt that finds Redis. */
    private synchronized ReactiveRedisMessageListenerContainer listeners() {
        if (listeners == null) {
            listeners = new ReactiveRedisMessageListenerContainer(connections);
        }
        return listeners;
    }

    /** Unwraps the envelope, and hands the body to the handler within a span that continues the publisher's trace. */
    private void deliver(BiConsumer<String, String> handler, String channel, String message) {
        var envelope = open(message);
        var context = new ReceiverContext<Map<String, String>>((carrier, key) -> carrier.get(key), Kind.CONSUMER);
        context.setCarrier(envelope.headers());
        context.setRemoteServiceName(PEER);
        var observation = Observation.createNotStarted("live.deliver", () -> context, observations)
                .contextualName("live deliver")
                .lowCardinalityKeyValue("messaging.system", "redis")
                .lowCardinalityKeyValue("messaging.operation", "process")
                .start();
        try (var scope = observation.openScope()) {
            handler.accept(channel, envelope.body());
        } catch (RuntimeException e) {
            observation.error(e);
            log.warn("A live event on {} could not be handled", channel, e);
        } finally {
            observation.stop();
        }
    }

    /** What travels on a channel. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Envelope(String traceparent, String body) {
    }

    private record Opened(Map<String, String> headers, String body) {
    }

    private String envelope(String traceparent, String body) {
        return json.writeValueAsString(new Envelope(traceparent, body));
    }

    /** The body and trace of a message; a message that is not an envelope is its own body, and starts a trace. */
    private Opened open(String message) {
        try {
            var tree = json.readTree(message);
            if (tree.isObject() && tree.path("body").isString()) {
                var traceparent = tree.path("traceparent");
                var headers = traceparent.isString() ? Map.of(TRACEPARENT, traceparent.asString()) : Map.<String, String>of();
                return new Opened(headers, tree.path("body").asString());
            }
        } catch (RuntimeException e) {
            log.debug("A message that is not JSON is delivered as it is: {}", e.toString());
        }
        return new Opened(Map.of(), message);
    }

    private void restored() {
        if (listening.compareAndSet(false, true)) {
            log.info("Live events are being received again");
        }
    }

    private void lost(String why) {
        if (listening.compareAndSet(true, false)) {
            log.warn("Live events are not being received from Redis, subscribing again until it is back: {}", why);
        } else {
            log.debug("Still not subscribed to live events: {}", why);
        }
    }

    /** Live events are best effort: warn once per outage, not for every event. */
    private void dropped(String subject, String why) {
        if (failing.compareAndSet(false, true)) {
            log.warn("Live events are not reaching Redis, they are dropped until it is back: {}", why);
        } else {
            log.debug("Dropped a live event on {}: {}", subject, why);
        }
    }
}
