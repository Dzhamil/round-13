package com.round13.backend.database;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/** Explicit one-time maintenance operation; never called during application startup. */
public final class BaselineTransition {
    private final DataSource dataSource;
    private final String schema;

    public BaselineTransition(DataSource dataSource, String schema) {
        if (schema == null || !schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("An explicit lowercase PostgreSQL schema is required");
        }
        this.dataSource = dataSource;
        this.schema = schema;
    }

    public boolean apply() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            connection.setSchema(schema);
            if (!lock(connection, "pg_try_advisory_lock")) {
                throw new IllegalStateException("Another baseline transition is running");
            }
            try {
                var current = migrations("classpath:db/migration");
                var validation = current.validateWithResult();
                var installed = current.info().current();
                if (validation.validationSuccessful && installed != null && installed.getVersion() != null
                        && installed.getVersion().compareTo(MigrationVersion.fromVersion("60")) >= 0) {
                    return current.migrate().migrationsExecuted > 0;
                }

                new LegacyMigrationHistory().verify(connection);
                // Repair retires only the manifest-verified history. Pending schema changes run normally.
                var upgrade = migrations("classpath:db/baseline-upgrade");
                upgrade.repair();
                upgrade.migrate();
                current.repair();
                current.migrate();
                current.validate();
                return true;
            } finally {
                lock(connection, "pg_advisory_unlock");
            }
        }
    }

    private Flyway migrations(String location) {
        var configuration = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations(location).cleanDisabled(true);
        if (location.equals("classpath:db/baseline-upgrade")) configuration.target("60");
        return configuration.load();
    }

    private boolean lock(Connection connection, String function) throws SQLException {
        try (var sql = connection.prepareStatement("SELECT " + function
                + "(hashtextextended(current_database() || ':' || ? || ':baseline60', 0))")) {
            sql.setString(1, schema);
            try (var result = sql.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }
}
