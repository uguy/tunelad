package org.tunelad.identification.internal;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.webclient.autoconfigure.WebClientAutoConfiguration;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerClientAutoConfiguration;
import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClient;
import org.springframework.cloud.loadbalancer.config.LoadBalancerAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Several replicas behind one name: spread, health and the failure when none is left, against stub sidecars. */
class CadenceBalancingTest {

    private static final String ANALYSIS = "[{\"tuneId\":\"t1\",\"start\":1.0,\"end\":2.0,\"confidence\":0.9}]";

    private final List<HttpServer> servers = new java.util.ArrayList<>();

    private final Map<Integer, AtomicInteger> analyses = new ConcurrentHashMap<>();

    @BeforeEach
    void reset() {
        servers.clear();
        analyses.clear();
    }

    @AfterEach
    void stop() {
        servers.forEach(server -> server.stop(0));
    }

    private HttpServer replica(int healthStatus) throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var port = server.getAddress().getPort();
        analyses.put(port, new AtomicInteger());
        server.createContext("/health", exchange -> {
            exchange.sendResponseHeaders(healthStatus, -1);
            exchange.close();
        });
        server.createContext("/identify", exchange -> {
            exchange.getRequestBody().readAllBytes();
            analyses.get(port).incrementAndGet();
            var bytes = ANALYSIS.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        servers.add(server);
        return server;
    }

    /** The name "identification" resolves to these replicas, as the DNS of a scaled compose service would. */
    @Configuration
    static class Replicas {
        static volatile List<Integer> ports = List.of();

        @Bean
        IdentificationInstances.Resolver resolver() {
            return (serviceId, ignoredPort) -> Flux.fromIterable(ports).map(port -> (ServiceInstance)
                    new DefaultServiceInstance("127.0.0.1:" + port, serviceId, "127.0.0.1", port, false));
        }
    }

    @Configuration
    @EnableConfigurationProperties(IdentificationProperties.class)
    @LoadBalancerClient(name = IdentificationInstances.SERVICE_ID, configuration = IdentificationInstances.class)
    static class Wiring {
    }

    private void withSource(List<HttpServer> replicas, java.util.function.Consumer<CadenceSource> test) {
        Replicas.ports = replicas.stream().map(server -> server.getAddress().getPort()).toList();
        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebClientAutoConfiguration.class, LoadBalancerAutoConfiguration.class,
                        ReactorLoadBalancerClientAutoConfiguration.class))
                .withUserConfiguration(Replicas.class, Wiring.class, SourceConfig.class)
                .withPropertyValues("tunelad.identification.url=lb://identification:8090",
                        "spring.cloud.loadbalancer.health-check.path.default=/health",
                        "spring.cloud.loadbalancer.health-check.initial-delay=0",
                        "spring.cloud.loadbalancer.health-check.interval=200ms",
                        "spring.cloud.loadbalancer.cache.ttl=100ms")
                .run(context -> test.accept(context.getBean(CadenceSource.class)));
    }

    @Configuration
    static class SourceConfig {
        @Bean
        CadenceSource source(org.springframework.web.reactive.function.client.WebClient.Builder builder,
                             IdentificationProperties properties,
                             org.springframework.beans.factory.ObjectProvider<org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction> balancer) {
            return new CadenceSource(builder, properties, balancer);
        }
    }

    private static void analyse(CadenceSource source, int times) {
        for (int i = 0; i < times; i++) {
            var tunes = source.detectAny(Flux.just(DefaultDataBufferFactory.sharedInstance.wrap(new byte[]{1}))).collectList().block();
            assertThat(tunes).hasSize(1);
        }
    }

    private static void settle() throws InterruptedException {
        Thread.sleep(800); // a few health check intervals
    }

    @Test
    void analyses_spread_over_the_healthy_replicas() throws Exception {
        var replicas = List.of(replica(200), replica(200), replica(200));
        withSource(replicas, source -> {
            try {
                settle();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            analyse(source, 9);
        });

        // Round-robin over a list whose order may change between health checks is not exactly even, but reaches every replica
        assertThat(analyses.values()).extracting(AtomicInteger::get).allMatch(count -> count >= 1).hasSize(3);
        assertThat(analyses.values().stream().mapToInt(AtomicInteger::get).sum()).isEqualTo(9);
    }

    @Test
    void an_unhealthy_replica_is_skipped() throws Exception {
        var replicas = List.of(replica(200), replica(503), replica(200));
        withSource(replicas, source -> {
            try {
                settle();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            analyse(source, 6);
        });

        assertThat(analyses.get(replicas.get(1).getAddress().getPort()).get()).isZero();
        assertThat(analyses.get(replicas.get(0).getAddress().getPort()).get()).isPositive();
        assertThat(analyses.get(replicas.get(2).getAddress().getPort()).get()).isPositive();
    }

    @Test
    void no_healthy_replica_fails_like_an_unavailable_service() throws Exception {
        var replicas = List.of(replica(503), replica(503));
        withSource(replicas, source -> {
            try {
                settle();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            assertThatThrownBy(() -> source.detectAny(Flux.just(DefaultDataBufferFactory.sharedInstance.wrap(new byte[]{1}))).collectList().block())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("analysis service answered 503");
        });
    }
}
