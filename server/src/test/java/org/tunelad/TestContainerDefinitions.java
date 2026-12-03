package org.tunelad;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.tunelad.infrastructure.observability.CollectedSpans;

/** What every application test needs around it: PostgreSQL, Valkey, and a stand-in for the identity provider. */
@TestConfiguration(proxyBeanMethods = false)
@Import({
        PostgresContainerDefinition.class,
        RedisContainerDefinition.class,
        TestSecurityConfiguration.class,
        CollectedSpans.class
})
public class TestContainerDefinitions {

    @Bean
    EventRecorder eventRecorder() {
        return new EventRecorder();
    }
}
