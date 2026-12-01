package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The enrichment spec's "Sources answer in a fixed order": declared data, then MusicBrainz, thesession.org, irishtune.info, then Wikipedia. */
class EnrichmentPropertiesTest {

    @EnableConfigurationProperties(EnrichmentProperties.class)
    static class Config {
    }

    @Test
    void musicbrainz_is_asked_first_of_the_external_sources_then_thesession_irishtune_and_wikipedia_by_default() {
        new ApplicationContextRunner().withUserConfiguration(Config.class).run(context ->
                assertThat(context.getBean(EnrichmentProperties.class).sources())
                        .containsExactly("declared-bands", "musicbrainz", "thesession", "irishtune", "wikipedia"));
    }

    @Test
    void the_musicbrainz_contact_is_the_public_repository_by_default() {
        new ApplicationContextRunner().withUserConfiguration(Config.class).run(context ->
                assertThat(context.getBean(EnrichmentProperties.class).musicbrainz().contact())
                        .isEqualTo("https://github.com/uguy/tunelad"));
    }

    @Test
    void the_musicbrainz_contact_can_be_configured() {
        new ApplicationContextRunner().withUserConfiguration(Config.class)
                .withPropertyValues("tunelad.enrichment.musicbrainz.contact=https://example.org/me").run(context ->
                        assertThat(context.getBean(EnrichmentProperties.class).musicbrainz().contact()).isEqualTo("https://example.org/me"));
    }

    @Test
    void automatic_enrichment_is_on_and_retries_an_incomplete_entity_after_a_week_by_default() {
        new ApplicationContextRunner().withUserConfiguration(Config.class).run(context -> {
            assertThat(context.getBean(EnrichmentProperties.class).automatic()).isTrue();
            assertThat(context.getBean(EnrichmentProperties.class).retryAfter()).isEqualTo(java.time.Duration.ofDays(7));
        });
    }

    @Test
    void automatic_enrichment_and_the_retry_age_can_be_configured() {
        new ApplicationContextRunner().withUserConfiguration(Config.class)
                .withPropertyValues("tunelad.enrichment.automatic=false", "tunelad.enrichment.retry-after=36h").run(context -> {
                    assertThat(context.getBean(EnrichmentProperties.class).automatic()).isFalse();
                    assertThat(context.getBean(EnrichmentProperties.class).retryAfter()).isEqualTo(java.time.Duration.ofHours(36));
                });
    }
}
