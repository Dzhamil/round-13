# Database Schema Consolidation

Normal installation uses the consolidated `V60__current_schema.sql` baseline, incremental schema changes starting at V61, and `R__required_roles.sql` supplying `ATHLETE`, `COACH`, and `ADMIN`. Version 60 is the retained historical checkpoint, not a chain of sixty installation scripts. V61 adds only hashed, expiring, single-use credentials for trainer-mediated password recovery; it does not alter existing accounts.

There are no automatic users, administrators, products, example content, or Google workbook registrations. Test data remains in test fixtures and the explicit frontend QA seed command, outside application startup.

## New Database

Start the application against an empty PostgreSQL database. Flyway applies the baseline, subsequent versioned migrations and the required-role migration normally. The application does not enable `baselineOnMigrate`, ignore missing migrations, or automatically run repair.

An initial panel administrator can be provisioned explicitly with `create-panel-admin.sql`, using psql 16 or later. Supply `ROUND13_PANEL_ADMIN_LOGIN` and `ROUND13_PANEL_ADMIN_PASSWORD_HASH` through the environment, then run psql against the intended database with `ON_ERROR_STOP=1` and that file. The hash must already be a valid BCrypt hash. This operation is separate from schema installation and does not overwrite an existing login.

## Existing Database

Run the one-time consolidation command before starting this application version against a legacy database. Only complete, successful V57-V60 histories with recognized scripts and checksums are accepted. Older, newer, incomplete, or modified histories stop before repair; they require a separately reviewed upgrade.

1. Stop the application and any other database writers. Use the normal database recovery procedure for the target environment before maintenance.
2. Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and `ROUND13_BASELINE_SCHEMA` explicitly. The schema is usually `public`. Do not put credentials in Git or shell command arguments.
3. Run `ops/database/consolidate.sh --apply` from the checkout containing this schema.
4. Start the application only after the command succeeds. Ordinary Flyway validation remains enabled.

The command verifies the old checksums, applies only the pending V58-V60 changes from `db/baseline-upgrade`, then uses Flyway repair to retire missing historical migrations and align the cumulative V60 record. Historical audit records remain in `flyway_schema_history`; application data is not recreated. The three upgrade scripts are not in the normal migration location and are never executed during a fresh installation.

Pending V58 adds web-access structures and credential epochs. Pending V59 revokes pre-transition refresh sessions without changing passwords. Pending V60 removes only the obsolete Telegram ID. Existing profiles, phones, password hashes, roles, trainer flags, training facts, payment facts, products, content, and workbook configuration are retained. No seed cleanup deletes existing business data.

The command can resume after interruption. After consolidation it applies pending post-baseline migrations normally; on a fully current validated database it does nothing. It does not run `clean` or disable validation globally. Do not replace this procedure with an unconditional repair command.

## Local Verification

Use the dedicated local PostgreSQL test instance and set `ROUND13_MIGRATION_TEST_URL`. Credentials for these disposable tests are `round13_test` / `round13_test`; the role needs database-creation permission. Do not point this test variable at an operational database.

```sh
ROUND13_MIGRATION_TEST_URL=jdbc:postgresql://127.0.0.1:63182/round13_test \
  ./mvnw -q clean test -DskipTests=false -Dtest=BaselineMigrationTest,NewDatabaseMigrationTest
```

Tests create and remove their own isolated schemas and a genuinely new temporary database. They compare new and upgraded schema structures, preserve account and business data, check repeat execution and interrupted transitions, and reject unknown history without modifying it. `legacy_v57.sql` is a test-only schema/history snapshot, not a retained production migration chain.

Flyway repair behavior is documented in the [official reference](https://documentation.red-gate.com/fd/repair-277578892.html).
