package com.round13.backend.database;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.sql.DriverManager;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "ROUND13_MIGRATION_TEST_URL", matches = ".+")
class NewDatabaseMigrationTest {
    @Test
    void createsAndMigratesAnEntireEmptyDatabaseWithoutDemoSeeds() throws Exception {
        String adminUrl = System.getenv("ROUND13_MIGRATION_TEST_URL");
        URI original = URI.create(adminUrl.substring("jdbc:".length()));
        assertThat(original.getHost()).isIn("127.0.0.1", "localhost", "::1");
        String name = "round13_fresh_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:" + new URI(original.getScheme(), original.getUserInfo(), original.getHost(),
                original.getPort(), "/" + name, original.getQuery(), null);
        try (var admin = DriverManager.getConnection(adminUrl, "round13_test", "round13_test");
             var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE " + name + " TEMPLATE template0");
            try {
                var migration = Flyway.configure().dataSource(url, "round13_test", "round13_test")
                        .locations("classpath:db/migration").load();
                assertThat(migration.migrate().migrationsExecuted).isEqualTo(3);
                migration.validate();
                try (var connection = DriverManager.getConnection(url, "round13_test", "round13_test");
                     var query = connection.createStatement(); var rows = query.executeQuery("""
                             SELECT (SELECT count(*) FROM roles), (SELECT count(*) FROM users),
                                 (SELECT count(*) FROM admin_accounts), (SELECT count(*) FROM shop_products),
                                 (SELECT count(*) FROM info_pages), (SELECT count(*) FROM google_sheet_spaces)
                             """)) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getInt(1)).isEqualTo(3);
                    for (int i = 2; i <= 6; i++) assertThat(rows.getInt(i)).isZero();
                }
                assertThat(migration.migrate().migrationsExecuted).isZero();
            } finally {
                sql.execute("DROP DATABASE " + name);
            }
        }
    }
}
