package com.round13.backend.module.auth.access;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

@Component
class AccessCapability {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final AccessAttemptRepository attempts;

    AccessCapability(AccessAttemptRepository attempts) {
        this.attempts = attempts;
    }

    String issue(UUID id) {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        return id + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }

    AccessAttempt lock(String capability) {
        if (capability == null || capability.length() != 80 || capability.charAt(36) != '.') {
            throw invalid();
        }
        UUID id;
        try {
            id = UUID.fromString(capability.substring(0, 36));
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
        return attempts.withCapabilityForUpdate(id, hash(capability))
                .filter(attempt -> attempt.expiresAt().isAfter(OffsetDateTime.now()))
                .orElseThrow(AccessCapability::invalid);
    }

    byte[] hash(String capability) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(capability.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Срок заявки истёк или заявка недоступна");
    }
}
