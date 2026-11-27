package com.round13.backend.module.auth.service;

import com.round13.backend.domain.RefreshTokenEntity;
import com.round13.backend.domain.RoleEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.domain.UserStatus;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.auth.dto.PhonePasswordLoginRequest;
import com.round13.backend.module.profile.service.ProfileAccessService;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.security.JwtService;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    private static final String PHONE = "+79393930920";
    private static final String PASSWORD = "existing-password";
    private final UserRepository users = mock(UserRepository.class);
    private final JwtService jwt = mock(JwtService.class);
    private final RefreshTokenService refresh = mock(RefreshTokenService.class);
    private final ProfileAccessService profiles = mock(ProfileAccessService.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final com.round13.backend.module.auth.access.WebAccessService pending = mock(com.round13.backend.module.auth.access.WebAccessService.class);
    private final AuthService auth = new AuthService(users, jwt, refresh, passwords,
            new RussianPhoneNormalizer(), profiles, pending, mock(com.round13.backend.module.auth.access.AccessRateLimiter.class));

    @BeforeEach
    void configureTokens() {
        when(pending.resume(anyString(), anyString())).thenThrow(new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        ReflectionTestUtils.setField(auth, "refreshTokenTtlDays", 30L);
        when(jwt.generateUserAccessToken(any(), anyList(), anyLong())).thenReturn("access");
        when(refresh.create(any(), anyString(), any())).thenReturn("refresh");
    }

    @Test
    void existingUserLogsInWithoutChangingIdentityPasswordOrRoles() {
        UserEntity user = user();
        String hash = user.getPasswordHash();
        RoleEntity role = user.getRole();
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.of(user));

        var tokens = auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest("8 (939) 393-09-20", PASSWORD));

        assertThat(tokens.getAccessToken()).isEqualTo("access");
        assertThat(tokens.getRefreshToken()).isEqualTo("refresh");
        assertThat(user.getRole()).isSameAs(role);
        assertThat(user.isTrainer()).isTrue();
        assertThat(user.getPhone()).isEqualTo(PHONE);
        assertThat(user.getPasswordHash()).isEqualTo(hash);
        assertThat(user.getCredentialEpoch()).isEqualTo(3);
        verify(jwt).generateUserAccessToken(user.getId(), List.of("ROLE_ADMIN"), 3);
        verify(profiles).requiresCompletion(user);
        verify(users, never()).save(any());
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void wrongPasswordDoesNotIssueTokensOrChangeTheExistingPassword() {
        UserEntity user = user();
        String hash = user.getPasswordHash();
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.of(user));

        assertError(() -> auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest(PHONE, "wrong-password")),
                ErrorCode.INVALID_CREDENTIALS);

        assertThat(user.getPasswordHash()).isEqualTo(hash);
        verifyNoInteractions(jwt, refresh, profiles);
        verify(users, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"BLOCKED", "DELETED"})
    void restrictedAccountCannotLoginEvenWithTheCorrectPassword(UserStatus status) {
        UserEntity user = user();
        user.setStatus(status);
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.of(user));

        assertError(() -> auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest(PHONE, PASSWORD)),
                status == UserStatus.BLOCKED ? ErrorCode.USER_BLOCKED : ErrorCode.USER_DELETED);

        verifyNoInteractions(jwt, refresh, profiles);
        verify(users, never()).save(any());
    }

    @Test
    void accountWithoutPasswordDoesNotGetAnImplicitPasswordOrTokens() {
        UserEntity user = user();
        user.setPasswordHash(null);
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.of(user));

        assertError(() -> auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest(PHONE, PASSWORD)),
                ErrorCode.INVALID_CREDENTIALS);

        assertThat(user.getPasswordHash()).isNull();
        verifyNoInteractions(jwt, refresh, profiles);
    }

    @Test
    void unknownPhoneDoesNotCreateAnAccount() {
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.empty());

        assertError(() -> auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest(PHONE, PASSWORD)),
                ErrorCode.INVALID_CREDENTIALS);

        verify(users, never()).save(any());
        verifyNoInteractions(jwt, refresh, profiles);
    }

    @Test
    void invalidPhoneIsRejectedBeforeDatabaseLookup() {
        assertError(() -> auth.loginByPhoneAndPassword(new PhonePasswordLoginRequest("123", PASSWORD)),
                ErrorCode.INVALID_CREDENTIALS);
        verifyNoInteractions(users, jwt, refresh, profiles);
    }

    @Test
    void refreshRotatesTokenForTheSameExistingUser() {
        UserEntity user = user();
        RefreshTokenEntity token = refreshToken(user);
        when(refresh.findUserId("previous-refresh")).thenReturn(user.getId());
        when(users.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        when(refresh.findByHash("previous-refresh")).thenReturn(token);

        assertThat(auth.refresh("previous-refresh").getAccessToken()).isEqualTo("access");

        var order = inOrder(refresh);
        order.verify(refresh).revoke("previous-refresh");
        order.verify(refresh).create(eq(user), anyString(), any());
        verify(jwt).generateUserAccessToken(user.getId(), List.of("ROLE_ADMIN"), 3);
    }

    @Test
    void expiredRefreshCannotIssueNewTokens() {
        UserEntity user = user();
        RefreshTokenEntity token = refreshToken(user);
        token.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        when(refresh.findUserId("expired")).thenReturn(user.getId());
        when(users.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        when(refresh.findByHash("expired")).thenReturn(token);

        assertError(() -> auth.refresh("expired"), ErrorCode.REFRESH_TOKEN_EXPIRED);
        verify(refresh, never()).revoke(anyString());
        verifyNoInteractions(jwt);
    }

    @Test
    void logoutRevokesOnlyTheCurrentUsersSessions() {
        UUID id = UUID.randomUUID();
        auth.logout(id);
        verify(refresh).revokeAllByUserId(id);
        verifyNoInteractions(users, jwt, profiles);
    }

    private UserEntity user() {
        RoleEntity role = new RoleEntity();
        role.setCode("ADMIN");
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setPhone(PHONE);
        user.setPasswordHash(passwords.encode(PASSWORD));
        user.setRole(role);
        user.setTrainer(true);
        user.setStatus(UserStatus.ACTIVE);
        user.setCredentialEpoch(3);
        return user;
    }

    private RefreshTokenEntity refreshToken(UserEntity user) {
        RefreshTokenEntity token = new RefreshTokenEntity();
        token.setUser(user);
        token.setExpiresAt(OffsetDateTime.now().plusDays(1));
        return token;
    }

    private static void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
