package org.tunelad;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TestContainerDefinitionsTest {

    @Test
    void postgres_definition_instances_share_the_container() {
        var first = new PostgresContainerDefinition().postgresContainer();
        var second = new PostgresContainerDefinition().postgresContainer();

        assertThat(second).isSameAs(first);
    }

    @Test
    void redis_definition_instances_share_the_container() {
        var first = new RedisContainerDefinition().valkeyContainer();
        var second = new RedisContainerDefinition().valkeyContainer();

        assertThat(second).isSameAs(first);
    }
}
