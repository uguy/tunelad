package org.tunelad;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

/**
 * PostgreSQL for application tests, serving both the R2DBC and the JDBC connection. Most tests import it through
 * {@link TestContainerDefinitions}. The singleton is shared across test contexts and stays alive until the JVM exits.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerDefinition {

    private static final SharedPostgreSQLContainer POSTGRES = new SharedPostgreSQLContainer();

    /** A connection of its own to the shared database, outside every pool: for tests that change session state or schemas. */
    public static java.sql.Connection newJdbcConnection() throws java.sql.SQLException {
        if (!POSTGRES.isRunning()) {
            POSTGRES.start();
        }
        return java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    @Bean(destroyMethod = "keepAlive")
    @ServiceConnection
    public PostgreSQLContainer postgresContainer() {
        return POSTGRES;
    }

    private static final class SharedPostgreSQLContainer extends PostgreSQLContainer {

        private SharedPostgreSQLContainer() {
            super("postgres:17");
            withCommand("postgres", "-c", "max_connections=250");
            withStartupTimeout(Duration.of(2, ChronoUnit.MINUTES));
        }

        public void keepAlive() {
            // The Spring context does not own this JVM-wide container.
        }
    }
}
