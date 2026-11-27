package com.round13.backend.module.auth.service;

import com.round13.backend.domain.UserEntity;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.profile.dto.SetWebPasswordRequest;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FirstPasswordService {

    private final UserRepository users;
    private final RussianPhoneNormalizer phones;
    private final PasswordEncoder passwords;
    private final RefreshTokenService refreshTokens;

    @Transactional
    public UUID setFirstPassword(String rawPhone, SetWebPasswordRequest request) {
        String phone = phones.normalize(rawPhone)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PHONE_FORMAT));
        validate(request);

        // The row lock serializes first-password attempts for the same account.
        UserEntity user = users.findByPhoneWithRoleForUpdate(phone)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.isBlocked()) {
            throw new BusinessException(ErrorCode.USER_BLOCKED);
        }
        if (user.isDeleted()) {
            throw new BusinessException(ErrorCode.USER_DELETED);
        }
        if (user.getPasswordHash() != null && !user.getPasswordHash().isBlank()) {
            throw new BusinessException(ErrorCode.PASSWORD_ALREADY_SET);
        }

        user.setPasswordHash(passwords.encode(request.password()));
        user.setCredentialEpoch(user.getCredentialEpoch() + 1);
        users.saveAndFlush(user);
        refreshTokens.revokeAllByUserId(user.getId());
        return user.getId();
    }

    private static void validate(SetWebPasswordRequest request) {
        if (request == null || request.password() == null || request.password().isBlank()
                || request.password().length() < 8
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!request.password().equals(request.passwordConfirmation())) {
            throw new BusinessException(ErrorCode.PASSWORD_CONFIRMATION_MISMATCH);
        }
    }
}
