package com.round13.backend.module.auth.access;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.auth.phone.PhoneVerificationGateway.Purpose;
import com.round13.backend.module.auth.service.RefreshTokenService;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PasswordRecoveryService {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Delivery(String temporaryPassword, OffsetDateTime expiresAt) {
        public static Delivery none() { return new Delivery(null, null); }
        @Override public String toString() { return "Delivery[redacted]"; }
    }
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private final UserRepository users;
    private final ProfileRepository profiles;
    private final AccessAttemptRepository attempts;
    private final TrainerAccessRequestRepository requests;
    private final RecoveryCodeRepository codes;
    private final AccessCapability capabilities;
    private final AccessRateLimiter rateLimiter;
    private final TrainerAccessPolicy policy;
    private final RussianPhoneNormalizer phones;
    private final PasswordEncoder passwords;
    private final RefreshTokenService refreshTokens;

    @Transactional
    public void request(String rawPhone, UUID trainerId, String origin) {
        String phone = phone(rawPhone);
        rateLimiter.acquire(AccessRateLimiter.Action.RECOVERY_START, phone, origin);
        attempts.lockNumber(phone);
        var user = users.findByPhoneWithRoleForUpdate(phone).orElse(null);
        var trainer = users.findByIdWithRole(trainerId).orElse(null);
        // The public response must not disclose whether a phone or trainer link exists.
        if (user == null || user.isBlocked() || user.isDeleted() || trainer == null
                || !policy.eligible(trainer, user.getId())) return;
        if (requests.hasRecoveryRequest(user.getId(), trainerId, user.getCredentialEpoch())) return;
        var profile = profiles.findByUserId(user.getId()).orElse(null);
        var name = profile == null ? new AccessAttempt.Name(null, null, null)
                : new AccessAttempt.Name(profile.getSurname(), profile.getFirstName(), profile.getPatronymic());
        UUID id = UUID.randomUUID();
        var attempt = new AccessAttempt(id, UUID.randomUUID(), Purpose.RESET_PASSWORD, user.getId(),
                user.getCredentialEpoch(), phone, name, null, AccessAttempt.Status.OPEN, null, null, null,
                OffsetDateTime.now().plusHours(24));
        attempts.insert(attempt, capabilities.hash(capabilities.issue(id)));
        requests.insert(UUID.randomUUID(), id, trainerId);
    }

    Delivery issue(AccessAttempt attempt, UUID requestId) {
        var user = users.findByIdForUpdate(attempt.userId()).orElseThrow(PasswordRecoveryService::invalid);
        validateSubject(attempt, user);
        OffsetDateTime expires = OffsetDateTime.now().plusMinutes(15);
        if (expires.isAfter(attempt.expiresAt())) expires = attempt.expiresAt();
        var secret = new StringBuilder(12);
        for (int i = 0; i < 12; i++) secret.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        codes.issue(requestId, capabilities.hash(secret.toString()), credentialHash(user), expires);
        return new Delivery(secret.substring(0, 4) + "-" + secret.substring(4, 8) + "-" + secret.substring(8), expires);
    }

    @Transactional
    public void complete(String rawPhone, String temporaryPassword, String password, String confirmation, String origin) {
        String phone = phone(rawPhone);
        rateLimiter.acquire(AccessRateLimiter.Action.RECOVERY_VERIFY, phone, origin);
        validatePassword(password, confirmation);
        String secret = temporaryPassword == null ? "" : temporaryPassword.strip().replace("-", "").toUpperCase(Locale.ROOT);
        if (password.replace("-", "").toUpperCase(Locale.ROOT).equals(secret)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Новый пароль должен отличаться от временного");
        }
        byte[] hash = capabilities.hash(secret);
        var reference = codes.find(phone, hash).orElseThrow(PasswordRecoveryService::invalid);
        var attempt = attempts.lock(reference.attemptId()).orElseThrow(PasswordRecoveryService::invalid);
        if (attempt.status() != AccessAttempt.Status.VERIFIED || !reference.requestId().equals(attempt.proofId())) throw invalid();
        var user = users.findByIdForUpdate(attempt.userId()).orElseThrow(PasswordRecoveryService::invalid);
        validateSubject(attempt, user);
        if (!MessageDigest.isEqual(reference.credentialHash(), credentialHash(user))) throw invalid();
        if (!codes.consume(reference.requestId(), hash)) throw invalid();
        user.setPasswordHash(passwords.encode(password));
        user.setCredentialEpoch(user.getCredentialEpoch() + 1);
        users.saveAndFlush(user);
        refreshTokens.revokeAllByUserId(user.getId());
        attempts.complete(attempt.id(), user.getId());
    }

    private void validateSubject(AccessAttempt attempt, UserEntity user) {
        if (attempt.purpose() != Purpose.RESET_PASSWORD || !attempt.expiresAt().isAfter(OffsetDateTime.now())
                || user.isBlocked() || user.isDeleted() || !attempt.phone().equals(user.getPhone())
                || attempt.expectedCredentialEpoch() != user.getCredentialEpoch()) throw invalid();
    }

    private String phone(String raw) {
        return phones.normalize(raw).orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PHONE_FORMAT));
    }

    private byte[] credentialHash(UserEntity user) {
        return capabilities.hash(user.getPasswordHash() == null ? "" : user.getPasswordHash());
    }

    private static void validatePassword(String password, String confirmation) {
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        if (!password.equals(confirmation)) throw new BusinessException(ErrorCode.PASSWORD_CONFIRMATION_MISMATCH);
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Временный пароль недействителен или срок его действия истёк");
    }
}
