package org.tunelad.media.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.media.AudioDurations;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** The waveforms of stored audio, by the audio's key. They go away with their audio. */
@Component
public class Waveforms implements AudioDurations {

    private final DatabaseClient client;

    Waveforms(DatabaseClient client) {
        this.client = client;
    }

    public Mono<Waveform> findById(String key) {
        return client.sql("SELECT file_key, status, peaks, computed_at, duration_seconds FROM media_waveforms WHERE file_key = :key")
                .bind("key", key)
                .map(row -> {
                    var peaks = row.get("peaks", Double[].class);
                    return new Waveform(row.get("file_key", String.class),
                            WaveformStatus.valueOf(row.get("status", String.class)),
                            peaks == null ? List.of() : Arrays.asList(peaks),
                            row.get("computed_at", Instant.class), row.get("duration_seconds", Integer.class));
                })
                .one();
    }

    /** Saves a pending waveform, replacing the one the key may have. */
    Mono<Void> savePending(String key) {
        return client.sql("""
                        INSERT INTO media_waveforms (file_key, status, peaks, computed_at)
                        VALUES (:key, 'PENDING', '{}', NULL)
                        ON CONFLICT (file_key) DO UPDATE SET status = 'PENDING', peaks = '{}', computed_at = NULL""")
                .bind("key", key)
                .then();
    }

    /** Saves a pending waveform unless the key has one already. */
    Mono<Void> ensurePending(String key) {
        return client.sql("""
                        INSERT INTO media_waveforms (file_key, status, peaks) VALUES (:key, 'PENDING', '{}')
                        ON CONFLICT (file_key) DO NOTHING""")
                .bind("key", key)
                .then();
    }

    /**
     * Records the outcome of the computation; does nothing when the key has no waveform, such as after its audio went.
     * Emits how many waveforms it updated, so that callers announce only what they saved.
     */
    Mono<Long> complete(String key, WaveformStatus status, List<Double> peaks, Integer durationSeconds) {
        var spec = client.sql("""
                        UPDATE media_waveforms SET status = :status, peaks = :peaks, computed_at = :computedAt,
                            duration_seconds = :duration
                        WHERE file_key = :key""")
                .bind("status", status.name())
                .bind("peaks", peaks.toArray(Double[]::new))
                .bind("computedAt", Instant.now())
                .bind("key", key);
        spec = durationSeconds == null ? spec.bindNull("duration", Integer.class) : spec.bind("duration", durationSeconds);
        return spec.fetch().rowsUpdated();
    }

    /**
     * The keys whose waveform is computed already, or failed to be. A READY waveform that has no duration, from before
     * durations were kept, is not: the backfill computes it again.
     */
    Flux<String> computedKeys() {
        return client.sql("""
                        SELECT file_key FROM media_waveforms
                        WHERE status = 'FAILED' OR (status = 'READY' AND duration_seconds IS NOT NULL)""")
                .map(row -> row.get("file_key", String.class))
                .all();
    }

    @Override
    public Mono<Map<String, Integer>> durationsOf(Collection<String> keys) {
        if (keys.isEmpty()) {
            return Mono.just(Map.of());
        }
        return client.sql("SELECT file_key, duration_seconds FROM media_waveforms WHERE file_key IN (:keys) AND duration_seconds IS NOT NULL")
                .bind("keys", keys)
                .map(row -> Map.entry(row.get("file_key", String.class), row.get("duration_seconds", Integer.class)))
                .all().collectMap(Map.Entry::getKey, Map.Entry::getValue);
    }
}
