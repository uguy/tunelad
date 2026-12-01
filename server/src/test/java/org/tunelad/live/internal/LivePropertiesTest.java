package org.tunelad.live.internal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class LivePropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(LiveConfig.class);

    @Test
    void defaultsToAFifteenSecondHeartbeat() {
        runner.run(context -> {
            var properties = context.getBean(LiveProperties.class);
            assertThat(properties.heartbeat()).isEqualTo(Duration.ofSeconds(15));
        });
    }

    @Test
    void bindsAnotherHeartbeat() {
        runner.withPropertyValues("tunelad.live.heartbeat=2s")
                .run(context -> {
                    var properties = context.getBean(LiveProperties.class);
                    assertThat(properties.heartbeat()).isEqualTo(Duration.ofSeconds(2));
                });
    }
}
