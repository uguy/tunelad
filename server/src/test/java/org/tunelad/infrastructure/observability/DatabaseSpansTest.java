package org.tunelad.infrastructure.observability;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.tunelad.AbstractApiTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** A request that reads the database leaves a client span for the query, which tells the service graph it is PostgreSQL. */
@Import(CollectedSpans.class)
class DatabaseSpansTest extends AbstractApiTest {

    private static final String BIND_VALUE = "bind-value-that-must-not-leak";

    @Autowired
    private CollectedSpans collected;

    @Test
    void a_repository_call_produces_a_postgresql_client_span_without_the_bind_values() {
        client.get().uri("/api/tracks/" + BIND_VALUE).exchange().expectStatus().isNotFound();

        await().untilAsserted(() -> assertThat(collected.spans())
                .anySatisfy(span -> {
                    assertThat(span.getKind()).isEqualTo(SpanKind.CLIENT);
                    assertThat(span.getAttributes().get(AttributeKey.stringKey("db.system"))).isEqualTo("postgresql");
                    assertThat(span.getAttributes().get(AttributeKey.stringKey("peer.service"))).isEqualTo("PostgreSQL");
                }));
        // The request's own spans carry the URL, which holds the value: only the database's must not
        var database = collected.spans().stream()
                .filter(span -> span.getAttributes().get(AttributeKey.stringKey("db.system")) != null).toList();
        assertThat(database).isNotEmpty().allSatisfy(span ->
                assertThat(span.getAttributes().toString()).doesNotContain(BIND_VALUE));
    }
}
