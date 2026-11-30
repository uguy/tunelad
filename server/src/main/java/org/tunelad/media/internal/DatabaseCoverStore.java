package org.tunelad.media.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.media.Cover;
import org.tunelad.media.CoverStore;
import reactor.core.publisher.Mono;

/** Keeps each cover as one {@code media_covers} row in PostgreSQL. */
@Component
class DatabaseCoverStore implements CoverStore {

    private final DatabaseClient client;

    DatabaseCoverStore(DatabaseClient client) {
        this.client = client;
    }

    @Override
    public Mono<Void> store(String key, byte[] image, String contentType) {
        return client.sql("""
                        INSERT INTO media_covers (cover_key, content_type, data) VALUES (:key, :contentType, :data)
                        ON CONFLICT (cover_key) DO UPDATE SET content_type = EXCLUDED.content_type, data = EXCLUDED.data""")
                .bind("key", key).bind("contentType", contentType).bind("data", image)
                .then();
    }

    @Override
    public Mono<Cover> find(String key) {
        return client.sql("SELECT content_type, data FROM media_covers WHERE cover_key = :key")
                .bind("key", key)
                .map(row -> new Cover(row.get("data", byte[].class), row.get("content_type", String.class)))
                .one();
    }

    @Override
    public Mono<Void> delete(String key) {
        return client.sql("DELETE FROM media_covers WHERE cover_key = :key").bind("key", key).then();
    }
}
