package org.tunelad;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import java.time.Duration;

/**
 * Valkey (Redis-compatible) for application tests: it holds the web sessions and carries live updates between
 * instances. Most tests import it through {@link TestContainerDefinitions}. The image is not named "redis", so the
 * service connection is declared by name. A test that starts Valkey itself (to have it unreachable, say) sets
 * {@code tunelad.test.valkey-container=false} and the {@code spring.data.redis.*} properties. The singleton is shared
 * across test contexts and stays alive until the JVM exits.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RedisContainerDefinition {

    public static final String IMAGE = "valkey/valkey:8-alpine";
    public static final int PORT = 6379;

    private static final SharedValkeyContainer VALKEY = new SharedValkeyContainer();

    @Bean(destroyMethod = "keepAlive")
    @ConditionalOnProperty(prefix = "tunelad.test", name = "valkey-container", havingValue = "true", matchIfMissing = true)
    @ServiceConnection(name = "redis")
    public GenericContainer<?> valkeyContainer() {
        return VALKEY;
    }

    private static final class SharedValkeyContainer extends GenericContainer<SharedValkeyContainer> {

        private SharedValkeyContainer() {
            super(IMAGE);
            withExposedPorts(PORT);
            waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));
            withStartupTimeout(Duration.ofMinutes(2));
        }

        public void keepAlive() {
            // The Spring context does not own this JVM-wide container.
        }
    }
}
