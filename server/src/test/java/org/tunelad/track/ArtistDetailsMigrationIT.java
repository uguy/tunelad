package org.tunelad.track;

import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.tunelad.PostgresContainerDefinition;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** The changeset that adds Artist details, run on its own schema and connection, with no application context: it applies on top of the others, rolls back and applies again. */
class ArtistDetailsMigrationIT {

    private static final String SCHEMA = "artist_details_rollback";

    /** The changesets that come after the Artist details ones in track.sql (the identification failure flag): rolled back first. */
    private static final int LATER_CHANGESETS = 1;

    private boolean has(java.sql.Connection connection, String table, String column) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT count(*) FROM information_schema.columns WHERE table_schema = ? AND table_name = ? AND column_name = ?")) {
            statement.setString(1, SCHEMA);
            statement.setString(2, table);
            statement.setString(3, column);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1) == 1;
            }
        }
    }

    private boolean hasTable(java.sql.Connection connection, String table) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = ?")) {
            statement.setString(1, SCHEMA);
            statement.setString(2, table);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1) == 1;
            }
        }
    }

    @Test
    void the_changeset_rolls_back_and_applies_again() throws Exception {
        try (var connection = PostgresContainerDefinition.newJdbcConnection()) {
            try (var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
                statement.execute("CREATE SCHEMA " + SCHEMA);
            }
            var database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(connection));
            database.setDefaultSchemaName(SCHEMA);
            database.setLiquibaseSchemaName(SCHEMA);
            try (var statement = connection.createStatement()) {
                statement.execute("SET search_path TO " + SCHEMA);
            }
            var liquibase = new Liquibase("db/changelog/track.sql", new ClassLoaderResourceAccessor(), database);

            liquibase.update("");
            assertThat(has(connection, "track_artists", "origin")).isTrue();
            assertThat(has(connection, "track_artists", "detail_sources")).isTrue();
            assertThat(has(connection, "track_albums", "description")).isTrue();
            assertThat(has(connection, "track_albums", "description_source")).isTrue();
            assertThat(has(connection, "track_band_members", "member_from")).isTrue();
            assertThat(has(connection, "track_band_members", "member_until")).isTrue();
            assertThat(hasTable(connection, "track_artist_instruments")).isTrue();

            assertThat(has(connection, "track_artists", "bio_url")).isTrue();

            liquibase.rollback(LATER_CHANGESETS + 1, "");
            assertThat(has(connection, "track_artists", "bio_url")).isFalse();
            assertThat(has(connection, "track_artists", "origin")).isTrue();
            liquibase.update("");
            liquibase.rollback(LATER_CHANGESETS + 2, "");
            assertThat(has(connection, "track_artists", "bio_url")).isFalse();
            assertThat(has(connection, "track_artists", "origin")).isFalse();
            assertThat(has(connection, "track_artists", "active_since")).isFalse();
            assertThat(has(connection, "track_artists", "bio")).isFalse();
            assertThat(has(connection, "track_artists", "website")).isFalse();
            assertThat(has(connection, "track_artists", "detail_sources")).isFalse();
            assertThat(has(connection, "track_albums", "description")).isFalse();
            assertThat(has(connection, "track_albums", "description_source")).isFalse();
            assertThat(has(connection, "track_band_members", "member_from")).isFalse();
            assertThat(has(connection, "track_band_members", "member_until")).isFalse();
            assertThat(hasTable(connection, "track_artist_instruments")).isFalse();
            // What came before stays
            assertThat(has(connection, "track_artists", "kind_source")).isTrue();

            liquibase.update("");
            assertThat(hasTable(connection, "track_artist_instruments")).isTrue();
        } finally {
            try (var connection = PostgresContainerDefinition.newJdbcConnection(); var statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
            }
        }
    }
}
