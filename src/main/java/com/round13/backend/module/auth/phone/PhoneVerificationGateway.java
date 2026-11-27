package com.round13.backend.module.auth.phone;

import java.time.Instant;
import java.util.UUID;

public interface PhoneVerificationGateway {
    enum Purpose { REGISTER, SET_PASSWORD, RESET_PASSWORD }

    record Binding(UUID operationId, UUID bindingId, String phone, Purpose purpose) {}
    record Challenge(UUID verificationId, Instant expiresAt, Instant resendAvailableAt) {}
    record Proof(UUID verificationId, UUID proofId, Instant verifiedAt, Instant proofExpiresAt) {}

    Challenge start(Binding binding, Instant operationExpiresAt, UUID idempotencyKey);

    Proof verify(Binding binding, UUID verificationId, String code, UUID idempotencyKey);
}
