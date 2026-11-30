package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The enrichment spec's "Sources answer in a fixed order": declared data, then thesession.org, then Wikipedia. */
class EnrichmentPropertiesTest {

    @EnableConfigurationProperties(EnrichmentProperties.class)
    static class Config {
    }

    @Test
    void wikipedia_is_asked_after_thesession_by_default() {
        new ApplicationContextRunner().withUserConfiguration(Config.class).run(context ->
                assertThat(context.getBean(EnrichmentProperties.class).sources())
                        .containsExactly("declared-bands", "thesession", "wikipedia"));
    }
}
