package org.tunelad;

import org.springframework.r2dbc.core.DatabaseClient;

import java.time.Duration;

import static org.awaitility.Awaitility.await;

public final class TestEventPublications {

    private TestEventPublications() {
    }

    public static void awaitNoPending(DatabaseClient db) {
        await().atMost(Duration.ofSeconds(30))
                .until(() -> db.sql("SELECT count(*) AS n FROM event_publication WHERE completion_date IS NULL")
                        .map(row -> row.get("n", Long.class))
                        .one()
                        .block(Duration.ofSeconds(30)) == 0);
    }
}
