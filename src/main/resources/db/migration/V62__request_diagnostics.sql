ALTER TABLE critical_error_events ADD COLUMN client_event_id uuid;
ALTER TABLE critical_error_events ADD COLUMN diagnostic_stage varchar(64);
ALTER TABLE critical_error_events ADD COLUMN duration_ms bigint;
ALTER TABLE critical_error_events ADD COLUMN app_version varchar(64);
CREATE UNIQUE INDEX idx_critical_error_client_event ON critical_error_events (client_event_id);
CREATE INDEX idx_critical_error_request_id ON critical_error_events (request_id);
