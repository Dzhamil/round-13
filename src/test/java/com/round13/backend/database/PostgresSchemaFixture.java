package com.round13.backend.database;

import org.flywaydb.core.Flyway;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

final class PostgresSchemaFixture implements AutoCloseable {
    final DriverManagerDataSource source = new DriverManagerDataSource(
            System.getenv("ROUND13_MIGRATION_TEST_URL"), "round13_test", "round13_test");
    final String schema = "baseline_test_" + UUID.randomUUID().toString().replace("-", "");
    final Connection connection;
    final String passwordHash = new BCryptPasswordEncoder().encode("Local-only-123!");

    PostgresSchemaFixture() throws SQLException {
        connection = source.getConnection();
        execute("CREATE SCHEMA " + schema);
        connection.setSchema(schema);
    }

    Flyway current() {
        return flyway("classpath:db/migration");
    }

    void legacy(int version) {
        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/fixtures/legacy_v57.sql"));
        if (version > 57) {
            Flyway.configure().configuration(flyway("classpath:db/baseline-upgrade").getConfiguration())
                    .validateOnMigrate(false).target(String.valueOf(version)).load().migrate();
        }
    }

    void seedAccountsAndRelatedData() throws SQLException {
        String[] roles = {"ADMIN", "COACH", "ATHLETE", "ATHLETE", "ATHLETE"};
        String[] statuses = {"ACTIVE", "ACTIVE", "PROFILE_INCOMPLETE", "BLOCKED", "DELETED"};
        try (var sql = connection.prepareStatement("""
                INSERT INTO users (id, phone, nickname, password_hash, role_id, status,
                    trainer, phone_verified_by_staff, phone_hidden, version, permanently_deleted)
                VALUES (?, ?, ?, ?, (SELECT id FROM roles WHERE code = ?), ?, ?, ?, ?, ?, ?)
                """)) {
            for (int i = 0; i < roles.length; i++) {
                sql.setObject(1, new UUID(0, i + 1));
                sql.setString(2, i == 4 ? null : "+7999000000" + (i + 1));
                sql.setString(3, "existing_" + (i + 1));
                sql.setString(4, i == 2 ? null : passwordHash);
                sql.setString(5, roles[i]);
                sql.setString(6, statuses[i]);
                sql.setBoolean(7, i < 2);
                sql.setBoolean(8, i < 2);
                sql.setBoolean(9, i == 2);
                sql.setLong(10, i + 3);
                sql.setBoolean(11, i == 4);
                sql.executeUpdate();
            }
        }
        execute("""
                INSERT INTO profiles (id, user_id, full_name, surname, first_name, patronymic, avatar_url)
                SELECT id, id, 'Existing Full Name', 'Existing', 'Full', 'Name', '/uploads/avatars/existing.jpg' FROM users;
                INSERT INTO user_trainer_links (id, trainer_id, student_id, remaining_trainings)
                VALUES ('00000000-0000-0000-0000-000000000010',
                    '00000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000003', 8);
                INSERT INTO refresh_tokens (user_id, token_hash, expires_at)
                VALUES ('00000000-0000-0000-0000-000000000001', 'test-refresh-hash', now() + interval '1 day');
                INSERT INTO training_sessions (id, title, type, start_time, duration_minutes, coach_user_id,
                    schedule2_enabled, price_per_person_kopecks)
                VALUES ('00000000-0000-0000-0000-000000000011', 'Existing group', 'GROUP', now(), 60,
                    '00000000-0000-0000-0000-000000000002', true, 150000);
                INSERT INTO training_participants (session_id, user_id, paid, attendance_status)
                VALUES ('00000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000003', true, 'PRESENT');
                INSERT INTO admin_accounts (login, password_hash) VALUES ('existing-admin', 'existing-hash');
                INSERT INTO info_pages (code, title, content) VALUES ('about', 'Real title', 'Maintained content');
                INSERT INTO google_sheet_spaces (display_name, spreadsheet_url, spreadsheet_id, active)
                VALUES ('Existing workbook', 'https://example.com/existing-sheet', 'existing-sheet', true);
                INSERT INTO shop_categories (id, title, description)
                VALUES ('00000000-0000-0000-0000-000000000020', 'Existing products', 'Maintained');
                INSERT INTO shop_products (code, title, category_id, price_amount)
                VALUES ('existing-product', 'Existing product', '00000000-0000-0000-0000-000000000020', 12345);
                INSERT INTO roles (id, code) VALUES (99, 'CUSTOM');
                """);
    }

    Map<String, List<String>> snapshot(boolean pendingCredentialUpgrade) throws SQLException {
        var snapshot = new TreeMap<String, List<String>>();
        for (String table : tables()) {
            String projection = "to_jsonb(t)";
            if ("users".equals(table)) projection = "jsonb_build_object('credential_epoch', 0) || (to_jsonb(t) - 'telegram_user_id')";
            if ("refresh_tokens".equals(table) && pendingCredentialUpgrade) projection += " || jsonb_build_object('revoked', true)";
            snapshot.put(table, strings("SELECT (" + projection + ")::text FROM \"" + table + "\" t ORDER BY 1"));
        }
        return snapshot;
    }

    Map<String, List<String>> shape() throws SQLException {
        return Map.of("columns", strings("""
                        SELECT c.relname || ':' || a.attname || ':' || format_type(a.atttypid, a.atttypmod)
                            || ':' || a.attnotnull || ':' || coalesce(pg_get_expr(d.adbin, d.adrelid), '')
                        FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                        JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped
                        LEFT JOIN pg_attrdef d ON d.adrelid = c.oid AND d.adnum = a.attnum
                        WHERE n.nspname = current_schema() AND c.relkind = 'r' AND c.relname <> 'flyway_schema_history'
                        ORDER BY c.relname, a.attname
                        """),
                "constraints", strings("""
                        SELECT c.relname || ':' || k.conname || ':' || pg_get_constraintdef(k.oid)
                        FROM pg_constraint k JOIN pg_class c ON c.oid = k.conrelid
                        JOIN pg_namespace n ON n.oid = c.relnamespace
                        WHERE n.nspname = current_schema() AND c.relname <> 'flyway_schema_history'
                        ORDER BY c.relname, k.conname
                        """),
                "indexes", strings("""
                        SELECT replace(indexdef, schemaname || '.', '') FROM pg_indexes
                        WHERE schemaname = current_schema() AND tablename <> 'flyway_schema_history'
                        ORDER BY tablename, indexname
                        """));
    }

    List<String> tables() throws SQLException {
        return strings("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'
                    AND table_name <> 'flyway_schema_history' ORDER BY table_name
                """);
    }

    List<String> strings(String query) throws SQLException {
        var values = new ArrayList<String>();
        try (var sql = connection.createStatement(); var rows = sql.executeQuery(query)) {
            while (rows.next()) values.add(rows.getString(1));
        }
        return values;
    }

    void execute(String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private Flyway flyway(String location) {
        return Flyway.configure().dataSource(source).schemas(schema).defaultSchema(schema).locations(location).load();
    }

    @Override
    public void close() throws SQLException {
        try (connection) {
            execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }
}
