package com.round13.backend.module.auth.controller;

import com.round13.backend.domain.*;
import com.round13.backend.exception.GlobalExceptionHandler;
import com.round13.backend.module.adminpanel.errorjournal.capture.CriticalErrorCaptureService;
import com.round13.backend.module.adminpanel.service.AdminPanelUserDetailsService;
import com.round13.backend.module.auth.mapper.RefreshTokenMapper;
import com.round13.backend.module.auth.service.*;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.profile.service.ProfileAccessService;
import com.round13.backend.module.profile.service.ProfileServiceUtil;
import com.round13.backend.module.user.repo.RoleRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.security.*;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = FirstPasswordWebFlowTest.Application.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:first-password-flow;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop", "app.auth.first-password.enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("first-password-flow-test")
@Transactional
class FirstPasswordWebFlowTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired ProfileRepository profiles;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    @MockBean JwtService jwt;
    @MockBean AdminPanelUserDetailsService panel;
    @MockBean CriticalErrorCaptureService errors;
    @MockBean com.round13.backend.module.auth.access.WebAccessService pending;
    @MockBean com.round13.backend.module.auth.access.AccessRateLimiter rateLimiter;

    @ParameterizedTest
    @ValueSource(strings = {"ATHLETE", "COACH", "ADMIN"})
    void firstPasswordThenLoginKeepsThePersistedAccountAndRole(String code) throws Exception {
        var user = account(code, null);
        long count = users.count();
        var before = stableAccount(user);
        var profile = jdbc.queryForMap("select * from profiles where user_id = ?", user.getId());
        when(jwt.generateUserAccessToken(eq(user.getId()), eq(java.util.List.of("ROLE_" + code)), eq(5L)))
                .thenReturn("first-password-access");

        mvc.perform(post("/api/auth/first-password").contentType("application/json").content(body("First-password-123")))
                .andExpect(status().isNoContent());
        entities.clear();
        var saved = users.findById(user.getId()).orElseThrow();
        assertThat(passwords.matches("First-password-123", saved.getPasswordHash())).isTrue();
        assertThat(saved.getCredentialEpoch()).isEqualTo(5L);

        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"phone\":\"89991234567\",\"password\":\"First-password-123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").value("first-password-access"))
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
        entities.flush();
        assertThat(users.count()).isEqualTo(count);
        assertThat(stableAccount(saved)).isEqualTo(before);
        assertThat(jdbc.queryForMap("select * from profiles where user_id = ?", user.getId())).isEqualTo(profile);
        verify(jwt).generateUserAccessToken(user.getId(), java.util.List.of("ROLE_" + code), 5L);
    }

    @Test
    void existingPasswordCannotBeReplacedThroughFirstSetup() throws Exception {
        var user = account("ADMIN", passwords.encode("Original-password-123"));
        var before = jdbc.queryForMap("select * from users where id = ?", user.getId());
        mvc.perform(post("/api/auth/first-password").contentType("application/json").content(body("First-password-123")))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("PASSWORD_ALREADY_SET"));
        assertThat(jdbc.queryForMap("select * from users where id = ?", user.getId())).isEqualTo(before);
    }

    @Test
    void unknownPhoneDoesNotCreateAnAccount() throws Exception {
        mvc.perform(post("/api/auth/first-password").contentType("application/json").content(body("First-password-123")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        assertThat(users.count()).isZero();
    }

    @Test
    void mismatchedConfirmationDoesNotSetThePassword() throws Exception {
        var user = account("ATHLETE", null);
        mvc.perform(post("/api/auth/first-password").contentType("application/json")
                        .content(body("Other-password-123")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_CONFIRMATION_MISMATCH"));
        assertThat(users.findById(user.getId()).orElseThrow().getPasswordHash()).isNull();
    }

    private UserEntity account(String code, String hash) {
        var role = new RoleEntity(); role.setCode(code); roles.saveAndFlush(role);
        var user = new UserEntity();
        user.setRole(role); user.setTrainer(!"ATHLETE".equals(code));
        user.setPhone("+79991234567"); user.setNickname("existing-user"); user.setPasswordHash(hash);
        user.setCredentialEpoch(4); user.setStatus(UserStatus.PROFILE_INCOMPLETE);
        users.saveAndFlush(user);
        var profile = new ProfileEntity(); profile.setUser(user); profile.setSurname("Existing");
        profile.setFirstName("First"); profile.setPatronymic("Name"); profile.setAvatarUrl("/uploads/existing.jpg");
        profiles.saveAndFlush(profile);
        return user;
    }

    private Map<String, Object> stableAccount(UserEntity user) {
        var row = new TreeMap<String, Object>(String.CASE_INSENSITIVE_ORDER);
        row.putAll(jdbc.queryForMap("select * from users where id = ?", user.getId()));
        for (String key : java.util.List.of("password_hash", "credential_epoch", "version", "updated_at")) row.remove(key);
        return row;
    }

    private String body(String confirmation) {
        return "{\"phone\":\"8 (999) 123-45-67\",\"password\":\"First-password-123\",\"passwordConfirmation\":\""
                + confirmation + "\"}";
    }

    @Configuration(proxyBeanMethods = false)
    @Profile("first-password-flow-test")
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = UserEntity.class)
    @EnableJpaRepositories(basePackages = {"com.round13.backend.module.user.repo", "com.round13.backend.module.profile.repo",
            "com.round13.backend.module.auth.repo"})
    @Import({SecurityConfig.class, PasswordEncoderConfig.class, FirstPasswordController.class, AuthController.class,
            FirstPasswordService.class, AuthService.class, RefreshTokenService.class, TokenHashService.class,
            RussianPhoneNormalizer.class, ProfileAccessService.class, ProfileServiceUtil.class, GlobalExceptionHandler.class})
    static class Application {
        @Bean RefreshTokenMapper refreshTokenMapper() { return Mappers.getMapper(RefreshTokenMapper.class); }
    }
}
