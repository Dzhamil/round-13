package com.round13.backend.database;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Properties;

final class LegacyMigrationHistory {
    private final Properties expected = new Properties();

    LegacyMigrationHistory() {
        try (var source = getClass().getResourceAsStream("/db/baseline-upgrade/legacy-history.properties")) {
            if (source == null) throw new IllegalStateException("Legacy migration manifest is missing");
            expected.load(source);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read legacy migration manifest", exception);
        }
    }

    int verify(Connection connection) throws SQLException {
        var applied = new HashSet<Integer>();
        try (var sql = connection.createStatement(); var rows = sql.executeQuery("""
                SELECT version, type, script, checksum, success
                FROM flyway_schema_history ORDER BY installed_rank
                """)) {
            while (rows.next()) {
                if (!rows.getBoolean("success")) throw invalid("Unsuccessful migration found");
                String type = rows.getString("type");
                if ("SCHEMA".equals(type)) continue;
                String version = rows.getString("version");
                if (!"SQL".equals(type) && !"DELETE".equals(type)) {
                    throw invalid("Unexpected migration type: " + type);
                }
                if (!rows.getString("script").equals(expected.getProperty(version + ".script"))
                        || rows.getObject("checksum") == null
                        || !rows.getString("checksum").equals(expected.getProperty(version + ".checksum"))) {
                    throw invalid("Unrecognized migration or checksum at version " + version);
                }
                if ("SQL".equals(type)) applied.add(Integer.parseInt(version));
            }
        }
        int current = applied.stream().mapToInt(Integer::intValue).max().orElse(0);
        if (current < 57 || current > 60 || applied.size() != current) {
            throw invalid("Expected complete legacy history ending at version 57, 58, 59 or 60");
        }
        return current;
    }

    private IllegalStateException invalid(String reason) {
        return new IllegalStateException(reason + "; database was not rebased");
    }
}
