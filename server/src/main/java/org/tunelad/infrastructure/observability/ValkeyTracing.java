package org.tunelad.infrastructure.observability;

import io.lettuce.core.tracing.MicrometerTracing;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Each Redis command of the session store and of live pub/sub is a client span, with {@code db.system=redis}, the
 * command as {@code db.operation} and {@code peer.service=valkey}, so that the service graph shows the edge
 * {@code tunelad -> valkey} like the one to PostgreSQL. Lettuce's Micrometer tracing records neither the keys nor the
 * values of a command.
 * <p>
 * This is what Spring Boot's {@code LettuceObservationAutoConfiguration} does, except for the name of the callee,
 * which it fixes as {@code Redis}: that auto-configuration is excluded in {@code application.yml}.
 */
@Configuration(proxyBeanMethods = false)
class ValkeyTracing {

    /** The callee, as the compose service is called. */
    static final String SERVICE = "valkey";

    @Bean
    ClientResourcesBuilderCustomizer lettuceTracingToValkey(ObservationRegistry observations) {
        return builder -> builder.tracing(new MicrometerTracing(observations, SERVICE));
    }
}
