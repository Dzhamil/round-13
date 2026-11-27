package com.round13.backend.module.auth.access;

import com.round13.backend.module.auth.phone.PhoneVerificationGateway.Purpose;

import java.time.OffsetDateTime;
import java.util.UUID;

record AccessAttempt(
        UUID id,
        UUID bindingId,
        Purpose purpose,
        UUID userId,
        Long expectedCredentialEpoch,
        String phone,
        Name name,
        String passwordHash,
        Status status,
        Method method,
        UUID proofId,
        UUID completedUserId,
        OffsetDateTime expiresAt
) {
    enum Status { OPEN, VERIFIED, COMPLETED, EXPIRED, CANCELLED }
    enum Method { SMS, TRAINER }
    record Name(String surname, String firstName, String patronymic) {}
}
