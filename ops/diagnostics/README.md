# Request Diagnostics

## Contract

Each HTTP attempt has one UUID in `X-Request-Id`. The browser creates it;
Nginx validates and forwards it without replacement; the backend puts it in
SLF4J MDC, response headers, stage logs and error-journal rows. Missing or
invalid identifiers are replaced at the trusted HTTP boundary. Retrying an
HTTP operation creates a new request ID. Redelivery of a diagnostic event
preserves its original request ID and event UUID and cannot overwrite a
previous event.

Request logging runs before authentication and does not depend on service
package names. The old package-based service aspect and second error-status
filter are removed. Authentication logs distinguish number normalization,
rate limiting, account lookup, password checking and token issuance.

The existing administrator error journal stores backend failures, rejected
authentication requests, and browser failures. Its details include request
ID, stage, duration and frontend/backend release. Expected validation and
credential rejections are not labelled internal failures. Unexpected backend
exceptions include a sanitized stack trace. If journal persistence fails,
the original HTTP result is preserved and the file log records the failure.

## Browser Failures

The ordinary API, session-refresh and administrator HTTP clients share one
diagnostic interceptor. Network failures, 15-second request timeouts and
server failures have different messages. The unexpected-failure message
shows the request ID for support. JavaScript errors, unhandled rejections,
React render failures and dynamic application-import failures are captured.

Reports use a separate same-origin fetch, not the instrumented client, to
avoid recursive reporting. The bounded queue keeps at most 20 sanitized
events for at most 15 days, with an in-memory fallback when browser storage
is unavailable. Delivery has a 5-second timeout and exponential backoff;
reconnection or reloading resumes delivery. Acknowledgement removes an event
only after storage succeeds; a repeated event UUID is idempotent. Anonymous
ingestion is limited to 30 reports per IP/minute and 300/minute process-wide,
with a 32 KiB request-body limit, bounded validated fields and a 5,000-report
daily process-wide ceiling. These bounds protect storage from anonymous spam.

No request bodies, passwords, bearer tokens or cookies are recorded. Known
secret assignments and phone numbers in error messages/stacks are redacted.
Paths omit query strings on client reports and proxy access logs. Client
reports are untrusted observations, not proof of the network root cause.
Browsers may expose only a generic network failure for DNS/TLS/CORS failures.
An offline device cannot immediately write to the server; a closed browser
or cleared/unavailable storage can lose undelivered observations. No promise
of infallible delivery or zero login failures is made.

Production JavaScript source maps are retained with the private release
artifacts, never published under `/var/www/round13`; Nginx blocks `.map`
requests as an additional safeguard. Use the recorded release and asset hash
to map minified frames to the matching sources.

## FirstVDS Operations

Production: https://kazan-round13.online, FirstVDS `45.66.15.158`.
SSH key: `/Users/dzhamil/.ssh/id_ed25519_round13_firstvds`.
Use `ssh -B en0 -o IdentitiesOnly=yes -i <key> root@45.66.15.158`.
Application: `/opt/round13/app.jar`; frontend: `/var/www/round13`;
receipt: `/opt/round13/release.json`; database: PostgreSQL `round13`.
Secrets stay in `/etc/round13/app.env` and `/etc/round13/google-sheets.env`.
Runtime coordination: `/srv/round13-runtime`. Do not use the former Beget
server or the repository's `srv/local-llm-control` fixture as live state.

New application diagnostics are under `/var/log/round13/`:

- `backend.log`: all backend logs, with `requestId` and explicit stage events;
- `nginx-access.log`: JSON request ID, path, status, duration and upstream status;
- `nginx-error.log`: proxy errors;
- `jvm-stderr.log`: JVM/bootstrap errors before normal logging is available.

Backend logs rotate daily and at 50 MB using Logback, with 15-day archive
history and cleanup on startup. Nginx/JVM logs rotate daily with a 15-day
retention limit. Database events older than 15 days are cleaned hourly,
beginning one minute after startup. OS service-management records and other
applications' logs are not modified by this policy.

For a supplied UUID, use `zgrep -F '<UUID>' /var/log/round13/backend.log*`
and `zgrep -F '<UUID>' /var/log/round13/nginx-access.log*`. In PostgreSQL:

```sql
SELECT occurred_at, source, request_id, diagnostic_stage, http_status,
       error_code, duration_ms, app_version, message, stack_trace
FROM critical_error_events WHERE request_id = '<UUID>' ORDER BY occurred_at;
```

The administrator UI journal supports request-ID search and shows the same
event. A proxy failure may have no backend request: look for its frontend
report using the original UUID, not the later delivery request's UUID.

## Release Gates

Run the focused request-filter, capture/sanitizer, auth and retention tests;
the mobile/desktop diagnostic and auth browser tests; both builds; migration
of an isolated PostgreSQL copy; Nginx syntax and logrotate validation. Production
negative checks must use deliberately invalid input, not password guesses,
credential resets, production database outages or a public crash endpoint.
Preserve users, roles, credentials, training data, Google configuration,
TLS certificates and unrelated virtual hosts. Installation keeps restricted
binary/config rollback artifacts. The V62 schema change is additive.

## Implementation Status

Implementation and scoped validation are in progress. No deployment is
claimed until the release receipt and live correlation checks are recorded.
