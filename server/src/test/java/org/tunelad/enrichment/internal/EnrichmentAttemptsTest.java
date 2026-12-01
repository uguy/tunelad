package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;
import reactor.core.publisher.Flux;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** The memory of automatic searches: what claims one, and that two claims at the same moment cannot both win. */
class EnrichmentAttemptsTest extends AbstractApiTest {

    @Autowired
    EnrichmentAttempts attempts;

    private boolean claim(String id, String input, boolean incomplete) {
        return Boolean.TRUE.equals(attempts.claim("album", id, input, incomplete).block(Duration.ofSeconds(30)));
    }

    private void attemptedDaysAgo(String id, int days) {
        db.sql("UPDATE enrichment_attempts SET attempted_at = now() - make_interval(days => :days) WHERE entity_id = :id")
                .bind("days", days).bind("id", id).fetch().rowsUpdated().block(Duration.ofSeconds(30));
    }

    @Test
    void two_claims_for_one_entity_and_input_win_once_however_many_run_at_the_same_time() {
        var wins = Flux.range(0, 40)
                .flatMap(i -> attempts.claim("album", "a1", "Dervish\nArc", false), 40)
                .filter(won -> won)
                .count().block(Duration.ofSeconds(30));

        assertThat(wins).isEqualTo(1);
        assertThat(count("enrichment_attempts", "entity_id = 'a1'")).isEqualTo(1);
    }

    @Test
    void the_same_claim_made_again_is_refused() {
        assertThat(claim("a1", "Dervish\nArc", true)).isTrue();
        assertThat(claim("a1", "Dervish\nArc", true)).isFalse();
        assertThat(claim("a1", "Dervish\nArc", false)).isFalse();
    }

    @Test
    void another_input_for_the_same_entity_is_claimed_again_once() {
        assertThat(claim("a1", "Dervish\nArc", false)).isTrue();

        var wins = Flux.range(0, 20).flatMap(i -> attempts.claim("album", "a1", "Dervish\nArc (2018)", false), 20)
                .filter(won -> won).count().block(Duration.ofSeconds(30));

        assertThat(wins).isEqualTo(1);
    }

    @Test
    void the_input_ignores_case_and_spacing() {
        assertThat(claim("a1", "Dervish\nArc", false)).isTrue();
        assertThat(claim("a1", "  DERVISH\n arc ", false)).isFalse();
    }

    @Test
    void entities_and_kinds_are_claimed_apart() {
        assertThat(claim("a1", "x", false)).isTrue();
        assertThat(claim("a2", "x", false)).isTrue();
        assertThat(attempts.claim("artist", "a1", "x", false).block(Duration.ofSeconds(30))).isTrue();
    }

    @Test
    void an_incomplete_entity_is_claimed_again_once_its_last_attempt_is_old_enough() {
        assertThat(claim("a1", "x", true)).isTrue();
        attemptedDaysAgo("a1", 6);
        assertThat(claim("a1", "x", true)).isFalse();

        attemptedDaysAgo("a1", 8);
        var wins = Flux.range(0, 20).flatMap(i -> attempts.claim("album", "a1", "x", true), 20)
                .filter(won -> won).count().block(Duration.ofSeconds(30));

        assertThat(wins).isEqualTo(1);
        assertThat(claim("a1", "x", true)).isFalse();
    }

    @Test
    void a_complete_entity_is_not_claimed_again_whatever_the_age_of_its_attempt() {
        assertThat(claim("a1", "x", false)).isTrue();
        attemptedDaysAgo("a1", 30);

        assertThat(claim("a1", "x", false)).isFalse();
    }
}
