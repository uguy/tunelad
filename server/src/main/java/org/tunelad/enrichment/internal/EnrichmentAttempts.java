package org.tunelad.enrichment.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Locale;

/**
 * The last automatic search for each Album, Artist and Tune, remembered in {@code enrichment_attempts} (ADR 0012): what it
 * was searched by (a hash of its identifying input) and when. A search is claimed before it starts, in one statement,
 * so that several events for one entity (a folder of files of one Album) start one search, even on several replicas.
 */
@Component
class EnrichmentAttempts {

    private final DatabaseClient client;

    private final EnrichmentProperties properties;

    EnrichmentAttempts(DatabaseClient client, EnrichmentProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    /**
     * Claims a search of the entity by this input and emits whether this call won it. It wins when the entity was never
     * searched, when it was searched by another input (a renamed Album), or, when {@code incomplete} says it still has empty
     * details, when its last attempt is at least {@code tunelad.enrichment.retry-after} old. Of two claims for one entity
     * and input at the same time exactly one wins: the primary key makes the other wait for the first and then find its
     * attempt too recent. The attempt is recorded with the claim.
     */
    Mono<Boolean> claim(String kind, String entityId, String input, boolean incomplete) {
        var now = OffsetDateTime.now();
        return client.sql("""
                        INSERT INTO enrichment_attempts (kind, entity_id, input_hash, attempted_at)
                        VALUES (:kind, :id, :hash, :now)
                        ON CONFLICT (kind, entity_id) DO UPDATE
                           SET input_hash = EXCLUDED.input_hash, attempted_at = EXCLUDED.attempted_at
                         WHERE enrichment_attempts.input_hash <> EXCLUDED.input_hash
                            OR (CAST(:incomplete AS BOOLEAN) AND enrichment_attempts.attempted_at <= :cutoff)""")
                .bind("kind", kind)
                .bind("id", entityId)
                .bind("hash", hash(input))
                .bind("now", now)
                .bind("incomplete", incomplete)
                .bind("cutoff", now.minus(properties.retryAfter()))
                .fetch().rowsUpdated()
                .map(rows -> rows > 0);
    }

    /** The input of a search, normalised so that case and spacing do not make it another one, as a short hash. */
    static String hash(String input) {
        var normalised = input == null ? "" : input.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalised.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
