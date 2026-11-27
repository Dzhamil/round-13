package com.round13.backend.module.auth.service;

import com.round13.backend.domain.RefreshTokenEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.auth.dto.AuthTokensResponse;
import com.round13.backend.module.auth.access.WebAccessService;
import com.round13.backend.module.auth.access.AccessRateLimiter;
import com.round13.backend.module.auth.dto.PhonePasswordLoginRequest;
import com.round13.backend.module.profile.service.ProfileAccessService;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.security.JwtService;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String ROLE_PREFIX = "ROLE_";

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final RussianPhoneNormalizer phoneNormalizer;
    private final ProfileAccessService profileAccess;
    private final WebAccessService webAccess;
    private final AccessRateLimiter rateLimiter;

    @Value("${security.refresh-token.ttl-days}")
    private long refreshTokenTtlDays;

    @Transactional
    public AuthTokensResponse loginByPhoneAndPassword(PhonePasswordLoginRequest request) {
        return loginByPhoneAndPassword(request, "local");
    }

    @Transactional
    public AuthTokensResponse loginByPhoneAndPassword(PhonePasswordLoginRequest request, String origin) {
        String phone = phoneNormalizer.normalize(request.phone())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        rateLimiter.acquire(AccessRateLimiter.Action.LOGIN, phone, origin);
        UserEntity user = userRepository.findByPhoneWithRoleForUpdate(phone).orElse(null);
        if (user == null) return AuthTokensResponse.pending(webAccess.resume(phone, request.password()));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        validateUserForAuth(user);
        return issueTokens(user);
    }

    @Transactional
    public AuthTokensResponse refresh(String rawRefreshToken) {
        UUID userId = refreshTokenService.findUserId(rawRefreshToken);
        UserEntity user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        validateUserForAuth(user);

        RefreshTokenEntity token = refreshTokenService.findByHash(rawRefreshToken);
        if (token.isRevoked()) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_REVOKED);
        }
        if (token.isExpiredAt(OffsetDateTime.now())) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        }
        refreshTokenService.revoke(rawRefreshToken);
        return issueTokens(user);
    }

    @Transactional
    public void logout(UUID userId) {
        refreshTokenService.revokeAllByUserId(userId);
    }

    private void validateUserForAuth(UserEntity user) {
        if (user.isBlocked()) {
            throw new BusinessException(ErrorCode.USER_BLOCKED);
        }
        if (user.isDeleted()) {
            throw new BusinessException(ErrorCode.USER_DELETED);
        }
    }

    private AuthTokensResponse issueTokens(UserEntity user) {
        profileAccess.requiresCompletion(user);
        String role = ROLE_PREFIX + user.getRole().getCode();
        String accessToken = jwtService.generateUserAccessToken(
                user.getId(), List.of(role), user.getCredentialEpoch()
        );
        OffsetDateTime refreshExpiresAt = OffsetDateTime.now().plusDays(refreshTokenTtlDays);
        String rawRefreshToken = UUID.randomUUID().toString() + UUID.randomUUID();
        String refreshToken = refreshTokenService.create(user, rawRefreshToken, refreshExpiresAt);
        return new AuthTokensResponse(accessToken, refreshToken);
    }
}
