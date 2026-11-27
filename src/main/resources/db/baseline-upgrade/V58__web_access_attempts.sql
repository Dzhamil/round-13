ALTER TABLE users ADD COLUMN credential_epoch BIGINT NOT NULL DEFAULT 0
    CHECK (credential_epoch >= 0);

CREATE TABLE web_access_attempts (
    id UUID PRIMARY KEY,
    binding_id UUID NOT NULL UNIQUE,
    capability_hash BYTEA NOT NULL UNIQUE CHECK (octet_length(capability_hash) = 32),
    purpose VARCHAR(16) NOT NULL CHECK (purpose IN ('REGISTER', 'SET_PASSWORD', 'RESET_PASSWORD')),
    user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    expected_credential_epoch BIGINT CHECK (expected_credential_epoch >= 0),
    phone VARCHAR(16) NOT NULL CHECK (phone ~ '^[+][1-9][0-9]{1,14}$'),
    surname VARCHAR(128),
    first_name VARCHAR(128),
    patronymic VARCHAR(128),
    pending_password_hash VARCHAR(255),
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'VERIFIED', 'COMPLETED', 'EXPIRED', 'CANCELLED')),
    verification_method VARCHAR(8) CHECK (verification_method IN ('SMS', 'TRAINER')),
    proof_id UUID UNIQUE,
    verified_at TIMESTAMPTZ,
    completed_user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_web_access_subject CHECK (
        (purpose = 'REGISTER' AND user_id IS NULL AND expected_credential_epoch IS NULL
            AND surname IS NOT NULL AND first_name IS NOT NULL AND patronymic IS NOT NULL)
        OR (purpose <> 'REGISTER' AND user_id IS NOT NULL AND expected_credential_epoch IS NOT NULL)
    ),
    CONSTRAINT ck_web_access_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_web_access_proof CHECK (
        (verification_method IS NULL AND proof_id IS NULL AND verified_at IS NULL AND status NOT IN ('VERIFIED', 'COMPLETED'))
        OR (verification_method IS NOT NULL AND proof_id IS NOT NULL AND verified_at IS NOT NULL)
    ),
    CONSTRAINT ck_web_access_completion CHECK (
        (status = 'COMPLETED' AND completed_user_id IS NOT NULL AND pending_password_hash IS NULL)
        OR (status <> 'COMPLETED' AND completed_user_id IS NULL)
    )
);

CREATE INDEX idx_web_access_resume ON web_access_attempts (phone, purpose, created_at DESC)
    WHERE status IN ('OPEN', 'VERIFIED');
CREATE INDEX idx_web_access_expiry ON web_access_attempts (expires_at);
CREATE INDEX idx_web_access_subject ON web_access_attempts (user_id) WHERE user_id IS NOT NULL;
CREATE INDEX idx_web_access_completed_user ON web_access_attempts (completed_user_id)
    WHERE completed_user_id IS NOT NULL;

CREATE TABLE web_access_trainer_requests (
    id UUID PRIMARY KEY,
    attempt_id UUID NOT NULL REFERENCES web_access_attempts(id) ON DELETE CASCADE,
    trainer_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (
        status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED', 'CLOSED_BY_SMS', 'EXPIRED')
    ),
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_web_access_request_resolution CHECK ((status = 'PENDING') = (resolved_at IS NULL))
);

CREATE UNIQUE INDEX uq_web_access_pending_request ON web_access_trainer_requests (attempt_id)
    WHERE status = 'PENDING';
CREATE INDEX idx_web_access_request_attempt ON web_access_trainer_requests (attempt_id, created_at DESC);
CREATE INDEX idx_web_access_trainer_inbox ON web_access_trainer_requests (trainer_id, status, created_at DESC);

CREATE TABLE web_access_rate_limits (
    scope VARCHAR(24) NOT NULL,
    subject_hash VARCHAR(64) NOT NULL,
    window_start TIMESTAMPTZ NOT NULL,
    hits INTEGER NOT NULL CHECK (hits > 0),
    PRIMARY KEY (scope, subject_hash, window_start)
);

CREATE INDEX idx_web_access_rate_expiry ON web_access_rate_limits(window_start);
