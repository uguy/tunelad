package org.tunelad.live.internal;

import lombok.extern.slf4j.Slf4j;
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

import java.time.Duration;
import java.util.List;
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
 */
@Slf4j
@Component
class RedisLiveBus implements LiveBus, SmartLifecycle {

    private record Pending(String subject, BiConsumer<String, String> handler) {
    }

    private static final Duration MAX_BACKOFF = Duration.ofSeconds(5);
    private static final Duration PUBLISH_TIMEOUT = Duration.ofSeconds(5);

    private final ReactiveStringRedisTemplate template;
    private final ReactiveRedisConnectionFactory connections;
    private ReactiveRedisMessageListenerContainer listeners;
    private final List<Pending> pending = new CopyOnWriteArrayList<>();
    private Disposable.Composite subscriptions = Disposables.composite();
    private volatile boolean running;
    private final AtomicBoolean failing = new AtomicBoolean();
    private final AtomicBoolean listening = new AtomicBoolean(true);

    RedisLiveBus(ReactiveStringRedisTemplate template, ReactiveRedisConnectionFactory connections) {
        this.template = template;
        this.connections = connections;
    }

    @Override
    public void publish(String subject, String body) {
        template.convertAndSend(subject, body)
                .timeout(PUBLISH_TIMEOUT)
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

    private static void deliver(BiConsumer<String, String> handler, String channel, String body) {
        try {
            handler.accept(channel, body);
        } catch (RuntimeException e) {
            log.warn("A live event on {} could not be handled", channel, e);
        }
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
