package org.tunelad.identification.internal;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.tunelad.identification.DetectedTune;
import org.tunelad.identification.IdentificationSource;
import reactor.core.publisher.Flux;

import java.net.URI;
import java.util.Collection;
import java.util.Comparator;

/** Asks the sidecar that runs Cadence's recognition engine (sidecar/identification), streaming the audio to it. */
@Component
class CadenceSource implements IdentificationSource {

    private final WebClient client;

    private final IdentificationProperties properties;

    /** The builder is Spring Boot's: it observes the call, so the sidecar's spans continue the application's trace. */
    CadenceSource(WebClient.Builder builder, IdentificationProperties properties,
                  ObjectProvider<ReactorLoadBalancerExchangeFilterFunction> balancer) {
        // lb://identification:8090 names a service that runs as several replicas: each call picks a healthy one
        var url = properties.url();
        if ("lb".equals(URI.create(url).getScheme())) {
            builder = builder.filter(balancer.getObject());
            // The balancer takes the host as the service id and the instance's address and port; the scheme must be real
            url = "http" + url.substring("lb".length());
        }
        this.client = builder.baseUrl(url).build();
        this.properties = properties;
    }

    @Override
    public Flux<DetectedTune> detectAny(Flux<DataBuffer> audio) {
        return request(audio, null).sort(Comparator.comparingDouble(DetectedTune::start));
    }

    private Flux<DetectedTune> request(Flux<DataBuffer> audio, Collection<String> tuneIds) {
        return client.post()
                .uri(uri -> {
                    uri.path("/identify");
                    if (tuneIds != null) {
                        uri.queryParam("tunes", String.join(",", tuneIds));
                    }
                    return uri.build();
                })
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(audio, DataBuffer.class)
                .retrieve()
                .bodyToFlux(DetectedTune.class)
                // The sidecar explains a refusal in its body: without it the log only says "400 Bad Request"
                .onErrorMap(WebClientResponseException.class, CadenceSource::explained)
                .timeout(properties.timeout());
    }

    private static final int MAX_EXPLANATION = 300;

    static IllegalStateException explained(WebClientResponseException error) {
        var body = error.getResponseBodyAsString().strip();
        var message = "analysis service answered " + error.getStatusCode().value();
        if (!body.isEmpty()) {
            message += ": " + (body.length() > MAX_EXPLANATION ? body.substring(0, MAX_EXPLANATION) + "..." : body);
        }
        return new IllegalStateException(message, error);
    }

    @Override
    public Flux<DetectedTune> detect(Flux<DataBuffer> audio, Collection<String> tuneIds) {
        if (tuneIds.isEmpty()) {
            return Flux.empty();
        }
        return request(audio, tuneIds)
                // Whatever the sidecar says, only the Tunes asked for are reported, in time order
                .filter(detected -> tuneIds.contains(detected.tuneId()))
                .sort(Comparator.comparingDouble(DetectedTune::start));
    }
}
