CREATE TABLE web_access_recovery_codes (
    request_id UUID PRIMARY KEY REFERENCES web_access_trainer_requests(id) ON DELETE CASCADE,
    secret_hash BYTEA NOT NULL UNIQUE CHECK (octet_length(secret_hash) = 32),
    credential_hash BYTEA NOT NULL CHECK (octet_length(credential_hash) = 32),
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ
);
