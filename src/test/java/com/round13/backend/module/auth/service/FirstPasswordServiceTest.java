package com.round13.backend.module.auth.service;

import com.round13.backend.domain.RoleEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.domain.UserStatus;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.profile.dto.SetWebPasswordRequest;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FirstPasswordServiceTest {

    private static final String PHONE = "+79393930920";
    private static final String PASSWORD = "individual-password";
    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final FirstPasswordService service = new FirstPasswordService(
            users, new RussianPhoneNormalizer(), passwords, refreshTokens
    );

    @Test
    void setsHashedPasswordOnExistingAccountAndPreservesItsIdentityAndRoles() {
        UserEntity user = existingUser(UserStatus.PROFILE_INCOMPLETE);
        UUID id = user.getId();
        RoleEntity role = user.getRole();

        UUID result = service.setFirstPassword("8 (939) 393-09-20", request(PASSWORD));

        assertThat(result).isEqualTo(id);
        assertThat(user.getId()).isEqualTo(id);
        assertThat(user.getPhone()).isEqualTo(PHONE);
        assertThat(user.getRole()).isSameAs(role);
        assertThat(user.isTrainer()).isTrue();
        assertThat(user.getStatus()).isEqualTo(UserStatus.PROFILE_INCOMPLETE);
        assertThat(user.isPhoneVerifiedByStaff()).isFalse();
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwords.matches(PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.getCredentialEpoch()).isEqualTo(1);
        verify(users).saveAndFlush(user);
        verify(refreshTokens).revokeAllByUserId(id);
    }

    @Test
    void secondAttemptCannotReplaceInstalledPassword() {
        UserEntity user = existingUser(UserStatus.ACTIVE);
        service.setFirstPassword(PHONE, request(PASSWORD));
        String originalHash = user.getPasswordHash();

        assertError(() -> service.setFirstPassword(PHONE, request("different-password")),
                ErrorCode.PASSWORD_ALREADY_SET);

        assertThat(user.getPasswordHash()).isEqualTo(originalHash);
        assertThat(user.getCredentialEpoch()).isEqualTo(1);
        verify(users).saveAndFlush(user);
        verify(refreshTokens).revokeAllByUserId(user.getId());
    }

    @Test
    void refusesUnknownPhoneWithoutCreatingAnAccount() {
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.empty());

        assertError(() -> service.setFirstPassword(PHONE, request(PASSWORD)), ErrorCode.USER_NOT_FOUND);

        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void rejectsInvalidPhoneBeforeLoadingAccount() {
        assertError(() -> service.setFirstPassword("123", request(PASSWORD)), ErrorCode.INVALID_PHONE_FORMAT);

        verifyNoInteractions(users, refreshTokens);
    }

    @Test
    void rejectsMismatchedConfirmationBeforeChangingAccount() {
        assertError(() -> service.setFirstPassword(PHONE, new SetWebPasswordRequest(PASSWORD, "different")),
                ErrorCode.PASSWORD_CONFIRMATION_MISMATCH);

        verifyNoInteractions(users, refreshTokens);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"       ", "short"})
    void rejectsInvalidPassword(String password) {
        assertError(() -> service.setFirstPassword(PHONE, request(password)), ErrorCode.INVALID_REQUEST);

        verifyNoInteractions(users, refreshTokens);
    }

    @Test
    void rejectsPasswordBeyondBcryptByteLimit() {
        assertError(() -> service.setFirstPassword(PHONE, request("\u0430".repeat(37))), ErrorCode.INVALID_REQUEST);

        verifyNoInteractions(users, refreshTokens);
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = {"BLOCKED", "DELETED"})
    void refusesRestrictedAccount(UserStatus status) {
        UserEntity user = existingUser(status);

        assertError(() -> service.setFirstPassword(PHONE, request(PASSWORD)),
                status == UserStatus.BLOCKED ? ErrorCode.USER_BLOCKED : ErrorCode.USER_DELETED);

        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getCredentialEpoch()).isZero();
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(refreshTokens);
    }

    private UserEntity existingUser(UserStatus status) {
        RoleEntity role = new RoleEntity();
        role.setCode("ADMIN");
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setPhone(PHONE);
        user.setStatus(status);
        user.setRole(role);
        user.setTrainer(true);
        when(users.findByPhoneWithRoleForUpdate(PHONE)).thenReturn(Optional.of(user));
        return user;
    }

    private static SetWebPasswordRequest request(String password) {
        return new SetWebPasswordRequest(password, password);
    }

    private static void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
