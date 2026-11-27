# Web Entry And Trainer Room

This is the primary verification runbook for browser entry and the trainer room.
Database installation and data-preserving upgrades are owned by [the database procedure](../database/README.md).

## Current Production Release (2026-11-27)

- Owner-authorized release `20261127-447f51ed` is installed at `https://kazan-round13.online`, from commit `447f51ed294d6814d5a7fe865460f6d8ee43bb91` on `feature/schedule2-trainer-roster-and-creation`. The branch is pushed; no merge to `dev` is claimed. Commit `629ac96` first recorded the previously deployed web implementation; subsequent commits contain the bounded roster display/search change and the restored-profile correction.
- Production readback checked all 117 eligible pupil labels, including 51 accounts without structured FIO that now display phone and nickname. A fresh authenticated browser confirmed the labels and found an existing pupil using an `8 (xxx) xxx-xx-xx` query. No roster link or participant mark was changed for this check.
- Old/new JAR migration bytes matched exactly. The account phone/password/role/credential fingerprint was preserved; no schema, credentials, Nginx, certificate, Google configuration or unrelated service changes were made. The first attempt rolled back on a diagnostic SQL typo; its corrected query and the final candidate passed. Public health and profile/roster/calendar/inbox API reads passed.
- The unrelated untracked phone-verification microservice remains outside this push and deployment. SMS is still a placeholder.

## Previous Production Release (2026-11-24)

- Owner-authorized release `20261124-7d17e9c7` was installed at `https://kazan-round13.online`; the local-only restriction no longer applied to that completed release. Its receipt records the exact dirty-source and artifact hashes. That installation used the preserved working tree, not a new commit or merge.
- The actual production V57 database was upgraded through the reviewed baseline transition to the current V60/V61 schema. A production clone upgrade, full existing-table preservation comparison, rollback and startup were rehearsed first. Installation preserved all 123 accounts, phones, password hashes, roles, profiles, six sessions and their six participant rows. Legacy refresh sessions are intentionally revoked and the Telegram identity column is removed.
- Production retains the existing owner's password and ADMIN/trainer flags. The owner selected trainer-mediated entry for accounts without a password: use the existing recovery request and trainer-issued temporary password to set a permanent password. Public number-only first-password setup remains disabled. SMS remains an informational placeholder.
- Public HTTPS health and the web login screen were checked after installation. Authenticated owner profile/calendar/roster returned 200; the roster contains 115 eligible pupils. All six existing sessions belonging to another trainer were opened through the API and payment/attendance/version values matched PostgreSQL. No real participant marks were changed merely for a deployment test. The populated Save flow had already been verified locally and through the separately approved Google probe below.
- All eight active trainer snapshots were automatically delivered to Google Sheets on startup without projection errors. The existing populated trainer tab was read back with full metadata, six weekly dates, boolean checkbox rules and grey headers. No exports remain pending. The owner's production calendar is empty; isolated local fixture trainings were not copied into production.
- Previous application/frontend/database artifacts are restricted under `/var/lib/round13/deployment-backups/20261124-7d17e9c7`. Existing Google credentials, avatar files, Nginx and unrelated applications were not replaced.
- Subsequent one-off clearing or deletion of trainer tabs must be proposed to the owner before execution, identifying existing data and whether it is present in the database. Do not delete real database-backed trainings as sheet cleanup. Ordinary post-commit DB-to-Sheets snapshot replacement remains automatic.

## Behaviour

- Entry starts with a normalized Russian phone number. The backend selects password login, first-password setup or registration. An unfinished registration resumes through password login.
- First-password setup changes only an existing account without a password. Account ID, roles, profile and trainer links are retained. Blocked/deleted accounts and existing passwords cannot be claimed through this operation.
- Unverified first-password setup remains disabled by default and is enabled only by the local Spring profile. Removing the frontend development-only button does not publicly enable this backend capability. Do not enable it on a public installation without the separately required identity-proof decision.
- Trainers see `Тренерская`; other users, including administrators without the trainer flag, see `Расписание`.
- Inside a training, both `Оплатил` and `Посетил` are editable checkboxes in each participant row. The latest owner decision explicitly enables payment editing; training parameters remain read-only. One Save action submits both columns with current participant versions. New trainings can also be confirmed with nobody present. Failed requests retain the draft; version conflicts require reloading current data before editing again.
- The first table-body row is `Все`, with a separate checkbox for each column. Selecting or clearing a column checkbox changes that column for all current participants without changing the other column. Mixed values show a native indeterminate state. Bulk changes remain a local draft until Save.
- Payment and attendance use cell-wide green checkbox controls, 56 CSS pixels high, in both participant and All rows. The two mark columns take approximately 60% of the table width. Native checkbox semantics, keyboard operation, visible focus, mixed state and disabled state are retained; pressing near either edge toggles only that control.
- Unpaid payment controls have a transparent background and red outline. Paid controls remain filled green with a check. This appearance also applies to the All-row payment control; attendance styling is unchanged.
- Trainer details, the pupil roster and the creation wizard use only the shared header back arrow. It returns to the previous trainer screen/step before leaving the room; header and swipe use the same action. Navigation is disabled during saves, and an inactive preserved wizard cannot override the roster's back action.
- Saving commits payment/attendance before immediately attempting the existing DB-to-Sheets mirror. The mirror includes the title, trainer, type, duration, location, price, pupil count, date and start/end times in Moscow time, plus pupils and their two boolean columns. Repeated saves replace the same personal-tab snapshot rather than appending duplicate tables. Metadata/header positions are part of the plan, so formatting does not depend on a fixed three-row block. No Apps Script or Sheets-to-DB training import is used.
- Exported titles and column/date/status headers have a light grey fill (#e9ecef). Catalogue/detail blocks have dark medium outer borders and visible solid grey internal separators; metadata and pupil bodies stay white. The ID/number column is 100 pixels wide to avoid broken words in its heading. Formatting is emitted in the existing batch, with no extra Google request round trips. On 2026-11-24 the same formatting was applied only to the existing live test tab; values, checkbox validation and the detail link were verified unchanged and the native Google view was inspected.
- `Мои ученики` contains registration, recovery and existing profile/relationship requests in one inbox and review dialog. Pending profile requests remain stored and actionable; their separate trainer screen and review routes were removed.
- Trainer pupil labels use the structured surname/first-name/patronymic fields. If those fields are blank, the label is phone followed by nickname, omitting absent parts. A restored legacy `full_name` alias is not treated as completed FIO. Roster search supports names/nicknames and formatted phone numbers, complete Russian 8/+7 variants and phone fragments; this does not rewrite account/profile data.
- Password-recovery requests appear at the top of `Тренерская` -> `Мои ученики`, marked `Восстановление пароля` with a red indicator. Opening the request exposes `Выдать временный пароль`; the trainer gives the issued temporary password to the pupil. The room button shows an incoming-request count, refreshed every ten seconds while visible. This is an in-app inbox, not a separate push notification channel.
- A trainer can create an offline pupil from `Добавить`. The new account has the ATHLETE role, confirmed staff verification, a profile and a trainer link, but no password. Existing phone numbers are rejected, not overwritten or merged by name.
- Recovery still uses a trainer-issued, one-time temporary password. SMS remains an informational placeholder.

## Isolated Browser Verification

Use a dedicated database named `round13_web_local_*`, not an operational database or its public schema. Run the ordinary backend against it with the `local` profile, a local-only JWT secret and loopback API port 8187. Do not copy Google workbook configuration or service-account credentials into this database. No Google write is part of this test.

From the application root, apply `frontend/scripts/qa/web-local-fixture.sql` to that database after normal Flyway installation. The fixture refuses other database names and adds only two test trainers. It does not overwrite existing passwords.

From `frontend/`, start the UI:

```sh
VITE_DEV_HTTPS=false VITE_DEV_API_PROXY_TARGET=http://127.0.0.1:8187 npm run dev -- --host 127.0.0.1 --port 5190 --strictPort
```

Run the opt-in, unmocked mobile and desktop flow:

```sh
ROUND13_REAL_FLOW=1 PLAYWRIGHT_BASE_URL=http://127.0.0.1:5190 PLAYWRIGHT_SKIP_WEBSERVER=1 npx playwright test e2e/trainer-room-real-flow.spec.ts --workers=1
```

The flow installs/logs in with the fixture trainer's password, approves a real registration in a second browser context, creates an offline pupil and a training, sets both columns through the All row, saves/reopens, clears both columns and saves/reopens again, then checks the student's calendar. Generated users and trainings remain only in the isolated database for inspection. Fixture credentials are test data in the test, not operational credentials.

Backend checks must explicitly use `-DskipTests=false`; the project otherwise skips tests. PostgreSQL flow tests require `ROUND13_MIGRATION_TEST_URL` and create/drop their own random schemas. Avoid concurrent Maven compilations against the same `target/` directory.

## Current Local Run

- UI: `http://127.0.0.1:5190`
- API: `http://127.0.0.1:8187`
- Database: `round13_web_local_20261120` in the existing disposable PostgreSQL container on port 63182.
- The unrelated service on port 8080 and the older frontend on port 5183 are not part of this run.
- This isolated verification does not itself authorize staging/production writes or Google changes. The separately authorized production release is recorded above; keep local fixtures and operational workbook writers separate.

## Separately Approved Live Sheets Probe

On 2026-11-23 the owner explicitly approved a real export into one separate test tab. The isolated verification runner used disposable in-memory H2, the ordinary creation/attendance services, real transactions and the real Google gateway. It did not expose a web server or enable schedulers. Only that short-lived process received the saved service-account key, through its environment.

Creation and a subsequent attendance/payment save both reached the same newly created tab `Тест выгрузки 23.11 · 39945c17`, gid `612427341`, in the existing Round13 workbook. Readback confirmed the complete card, exactly two pupil rows and different payment/attendance booleans. The native Google view was visually checked at 100% zoom. No shared directory or existing personal tab was written; the normal localhost database still has no workbook configured. This one-off approval is not permission to run local and production databases as simultaneous writers of operational trainer tabs.
