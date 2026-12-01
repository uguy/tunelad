package org.tunelad.live.internal;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.ReactiveSubscription;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.tunelad.RedisContainerDefinition;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Spike for openspec change shared-state-in-redis: a pattern subscription on the reactive listener container goes on
 * delivering after Valkey is stopped and started again, once the flux is wrapped in a retry and a repeat. Valkey is
 * started by the test on a fixed port, so that the restarted server is found at the same address.
 */
class RedisPubSubResilienceSpikeTest {

    private static final int PORT = freePort();
    private static final GenericContainer<?> valkey = newValkey();
    private static LettuceConnectionFactory connections;
    private static ReactiveRedisMessageListenerContainer listeners;

    @AfterAll
    static void tearDown() {
        if (listeners != null) listeners.destroy();
        if (connections != null) connections.destroy();
        valkey.stop();
    }

    @Test
    void a_pattern_subscription_resumes_after_valkey_is_restarted() {
        valkey.start();
        connections = new LettuceConnectionFactory("localhost", PORT);
        connections.afterPropertiesSet();
        listeners = new ReactiveRedisMessageListenerContainer(connections);
        var template = new ReactiveStringRedisTemplate(connections);

        List<String> received = new CopyOnWriteArrayList<>();
        Disposable subscription = Flux.defer(() -> listeners.receive(PatternTopic.of("tunelad.*")))
                // whether the flux errors or completes when the connection is lost, subscribe again
                .repeatWhen(completions -> completions.delayElements(Duration.ofMillis(500)))
                .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofMillis(200)).maxBackoff(Duration.ofSeconds(2)))
                .map(ReactiveSubscription.Message::getMessage)
                .subscribe(received::add);

        try {
            await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(200)).until(() -> {
                template.convertAndSend("tunelad.library.before", "before").onErrorComplete().block(Duration.ofSeconds(5));
                return received.contains("before");
            });

            valkey.stop();
            valkey.start();

            // Messages published while the subscription is being restored are lost: keep publishing until one arrives
            await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).until(() -> {
                template.convertAndSend("tunelad.library.after", "after").onErrorComplete().block(Duration.ofSeconds(5));
                return received.contains("after");
            });
            assertThat(received).contains("before", "after");
        } finally {
            subscription.dispose();
        }
    }

    private static GenericContainer<?> newValkey() {
        var container = new GenericContainer<>(RedisContainerDefinition.IMAGE)
                .withExposedPorts(RedisContainerDefinition.PORT)
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));
        container.setPortBindings(List.of(PORT + ":" + RedisContainerDefinition.PORT));
        return container;
    }

    private static int freePort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
