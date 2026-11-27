package com.round13.backend.database;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "ROUND13_MIGRATION_TEST_URL", matches = ".+")
class BaselineMigrationTest {
    @Test
    void freshDatabaseContainsOnlyRequiredRolesAndSupportsWebAccounts() throws Exception {
        try (var database = new PostgresSchemaFixture()) {
            var migration = database.current();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(3);
            migration.validate();
            assertThat(database.strings("SELECT code FROM roles ORDER BY code"))
                    .containsExactly("ADMIN", "ATHLETE", "COACH");
            for (String table : database.tables()) {
                if (!"roles".equals(table)) {
                    assertThat(database.strings("SELECT count(*) FROM \"" + table + "\""))
                            .as(table).containsExactly("0");
                }
            }
            database.seedAccountsAndRelatedData();
            assertThat(database.strings("SELECT password_hash FROM users WHERE phone = '+79990000001'"))
                    .containsExactly(database.passwordHash);
            assertThat(new BCryptPasswordEncoder().matches("Local-only-123!", database.passwordHash)).isTrue();
            var before = database.snapshot(false);
            assertThat(migration.migrate().migrationsExecuted).isZero();
            assertThat(new BaselineTransition(database.source, database.schema).apply()).isFalse();
            assertThat(database.snapshot(false)).isEqualTo(before);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {57, 58, 59, 60})
    void existingDatabasePreservesAccountsAndBusinessData(int version) throws Exception {
        try (var database = new PostgresSchemaFixture(); var fresh = new PostgresSchemaFixture()) {
            database.legacy(version);
            database.seedAccountsAndRelatedData();
            if (version < 60) database.execute("UPDATE users SET telegram_user_id = 123000 + version");
            if (version >= 58) database.execute("UPDATE users SET credential_epoch = 7");
            var before = database.snapshot(version < 59);
            var transition = new BaselineTransition(database.source, database.schema);

            assertThat(transition.apply()).isTrue();
            var after = database.snapshot(false);
            for (var entry : before.entrySet()) assertThat(after.get(entry.getKey())).as(entry.getKey()).isEqualTo(entry.getValue());
            assertThat(database.strings("SELECT password_hash FROM users WHERE phone = '+79990000001'"))
                    .containsExactly(database.passwordHash);
            assertThat(database.strings("SELECT count(*) FROM users")).containsExactly("5");
            fresh.current().migrate();
            assertThat(database.shape()).isEqualTo(fresh.shape());
            database.current().validate();
            assertThat(database.current().migrate().migrationsExecuted).isZero();
            assertThat(transition.apply()).isFalse();
            assertThat(database.snapshot(false)).isEqualTo(after);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE flyway_schema_history SET checksum = checksum + 1 WHERE version = '3'",
            "DELETE FROM flyway_schema_history WHERE version = '20'",
            "UPDATE flyway_schema_history SET version = '61' WHERE version = '57'"
    })
    void unknownOrDamagedHistoryIsRejectedBeforeAnyRepair(String damage) throws Exception {
        try (var database = new PostgresSchemaFixture()) {
            database.legacy(57);
            database.seedAccountsAndRelatedData();
            database.execute(damage);
            var history = database.strings("SELECT to_jsonb(h)::text FROM flyway_schema_history h ORDER BY installed_rank");
            var before = database.snapshot(false);
            assertThatThrownBy(() -> new BaselineTransition(database.source, database.schema).apply())
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("not rebased");
            assertThat(database.snapshot(false)).isEqualTo(before);
            assertThat(database.strings("SELECT to_jsonb(h)::text FROM flyway_schema_history h ORDER BY installed_rank"))
                    .isEqualTo(history);
        }
    }

    @Test
    void interruptedTransitionCanResumeAfterRetiringOldHistory() throws Exception {
        try (var database = new PostgresSchemaFixture()) {
            database.legacy(57);
            database.seedAccountsAndRelatedData();
            var before = database.snapshot(true);
            Flyway.configure().dataSource(database.source).schemas(database.schema).defaultSchema(database.schema)
                    .locations("classpath:db/baseline-upgrade").load().repair();
            assertThat(new BaselineTransition(database.source, database.schema).apply()).isTrue();
            var after = database.snapshot(false);
            for (var entry : before.entrySet()) assertThat(after.get(entry.getKey())).as(entry.getKey()).isEqualTo(entry.getValue());
            database.current().validate();
        }
    }
}
