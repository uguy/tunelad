package org.tunelad.identification.internal;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.web.reactive.function.client.WebClient;
import org.tunelad.AbstractApiTest;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** The call to the sidecar carries the trace, so the sidecar's spans join the application's trace. */
class CadenceSourceTracingTest extends AbstractApiTest {

    @Autowired
    private WebClient.Builder builder;

    private HttpServer sidecar;

    @AfterEach
    void stop() {
        sidecar.stop(0);
    }

    @Test
    void the_request_to_the_sidecar_has_a_traceparent_header() throws IOException {
        var traceparent = new AtomicReference<String>();
        sidecar = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        sidecar.createContext("/identify", exchange -> {
            traceparent.set(exchange.getRequestHeaders().getFirst("traceparent"));
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        sidecar.start();
        var source = new CadenceSource(builder, new IdentificationProperties(
                "http://localhost:" + sidecar.getAddress().getPort(), Duration.ofSeconds(5), 0.5), new org.springframework.beans.factory.support.StaticListableBeanFactory().getBeanProvider(org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction.class));

        source.detectAny(Flux.just(DefaultDataBufferFactory.sharedInstance.wrap(new byte[]{1}))).collectList().block();

        assertThat(traceparent.get()).matches("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}");
    }
}
