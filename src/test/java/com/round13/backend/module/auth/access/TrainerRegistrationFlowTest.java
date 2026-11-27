package com.round13.backend.module.auth.access;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.round13.backend.domain.*;
import com.round13.backend.exception.GlobalExceptionHandler;
import com.round13.backend.module.adminpanel.errorjournal.capture.CriticalErrorCaptureService;
import com.round13.backend.module.adminpanel.service.AdminPanelUserDetailsService;
import com.round13.backend.module.auth.controller.AuthController;
import com.round13.backend.module.auth.controller.FirstPasswordController;
import com.round13.backend.module.auth.mapper.RefreshTokenMapper;
import com.round13.backend.module.auth.service.*;
import com.round13.backend.module.members.controller.TrainerRosterController;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.members.service.TrainerInboxService;
import com.round13.backend.module.members.service.TrainerStudentRegistration;
import com.round13.backend.module.verification.service.StudentVerificationService;
import com.round13.backend.module.verification.controller.StudentVerificationController;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.profile.service.ProfileAccessService;
import com.round13.backend.module.profile.service.ProfileServiceUtil;
import com.round13.backend.module.user.repo.RoleRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.security.*;
import com.round13.backend.security.jwt.JwtClaimsValidator;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.DriverManager;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = TrainerRegistrationFlowTest.Application.class, properties = {
        "spring.datasource.driver-class-name=org.postgresql.Driver", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true", "app.jwt.secret=registration-flow-test-only-32-characters",
        "app.auth.first-password.enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("trainer-registration-test")
@EnabledIfEnvironmentVariable(named = "ROUND13_MIGRATION_TEST_URL", matches = ".+")
class TrainerRegistrationFlowTest {
    private static final String SCHEMA = "registration_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final String PHONE = "+79991234567";
    private static final String PASSWORD = "Registration-123";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired ProfileRepository profiles;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @MockBean AdminPanelUserDetailsService panel;
    @MockBean CriticalErrorCaptureService errors;
    private UserEntity first, second;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) throws Exception {
        try (var connection = DriverManager.getConnection(url(), username(), password());
             var statement = connection.createStatement()) {
            statement.execute("create schema " + SCHEMA);
        }
        properties.add("spring.datasource.url", () -> url() + (url().contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        properties.add("spring.datasource.username", TrainerRegistrationFlowTest::username);
        properties.add("spring.datasource.password", TrainerRegistrationFlowTest::password);
        properties.add("spring.flyway.schemas", () -> SCHEMA);
        properties.add("spring.flyway.default-schema", () -> SCHEMA);
    }

    @AfterAll
    static void removeTestSchema() throws Exception {
        try (var connection = DriverManager.getConnection(url(), username(), password());
             var statement = connection.createStatement()) {
            statement.execute("drop schema if exists " + SCHEMA + " cascade");
        }
    }

    @BeforeEach
    void prepare() {
        jdbc.execute("truncate web_access_rate_limits, web_access_attempts, users cascade");
        first = trainer("+79990000001", "First");
        second = trainer("+79990000002", "Second");
    }

    @Test
    void trainerCreatesAnOfflineStudentWhoSetsTheirOwnPasswordWithoutChangingIdentity() throws Exception {
        mvc.perform(post("/api/trainer/students/schedule-roster/new").contentType("application/json")
                .content(studentBody())).andExpect(status().isUnauthorized());
        var created = response(mvc.perform(post("/api/trainer/students/schedule-roster/new")
                .header("Authorization", bearer(first)).contentType("application/json").content(studentBody()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.linked").value(true))
                .andReturn().getResponse().getContentAsString());
        UUID id = UUID.fromString(created.path("id").asText());
        var before = users.findByIdWithRole(id).orElseThrow();
        assertThat(before.getPasswordHash()).isNull();
        assertThat(before.getRole().getCode()).isEqualTo("ATHLETE");
        assertThat(before.isTrainer()).isFalse();
        assertThat(before.isPhoneVerifiedByStaff()).isTrue();
        entry(PHONE, "FIRST_PASSWORD");
        mvc.perform(post("/api/auth/first-password").contentType("application/json").content(json.writeValueAsString(Map.of(
                "phone", PHONE, "password", PASSWORD, "passwordConfirmation", PASSWORD))))
                .andExpect(status().isNoContent());
        entry(PHONE, "PASSWORD");
        var login = response(mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", PHONE, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(jwt.getUserId(jwt.validateAndParse(login.path("accessToken").asText()))).isEqualTo(id);
        assertThat(users.count()).isEqualTo(3);
        assertThat(profiles.findByUserId(id).orElseThrow().getSurname()).isEqualTo("Ivanov");
        assertThat(jdbc.queryForObject("select count(*) from user_trainer_links where trainer_id = ? and student_id = ?",
                Integer.class, first.getId(), id)).isEqualTo(1);
        mvc.perform(post("/api/trainer/students/schedule-roster/new").header("Authorization", bearer(second))
                .contentType("application/json").content(studentBody()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PHONE_EXISTS"));
        assertThat(users.count()).isEqualTo(3);
    }

    @Test
    void phoneEntrySelectsLoginRegistrationOrPendingLoginAndDoesNotGrantAccess() throws Exception {
        entry(first.getPhone(), "PASSWORD");
        entry(PHONE, "REGISTER");
        register();
        entry(PHONE, "PASSWORD");
        mvc.perform(post("/api/auth/entry").contentType("application/json").content("{\"phone\":\"123\"}"))
                .andExpect(status().isBadRequest());
        jdbc.update("update users set password_hash = null, status = 'BLOCKED' where id = ?", first.getId());
        entry(first.getPhone(), "PASSWORD");
        mvc.perform(post("/api/auth/first-password").contentType("application/json").content(json.writeValueAsString(Map.of(
                "phone", first.getPhone(), "password", PASSWORD, "passwordConfirmation", PASSWORD))))
                .andExpect(status().isForbidden());
    }

    @Test
    void profileConfirmationUsesTheSameTrainerInboxWithoutDroppingExistingRequests() throws Exception {
        String capability = register();
        assign(capability, first.getId());
        review(first, UUID.fromString(inbox(first).get(0).path("id").asText()), true);
        var student = users.findByPhone(PHONE).orElseThrow();
        var request = response(mvc.perform(post("/api/verification").header("Authorization", bearer(student))
                .contentType("application/json").content(json.writeValueAsString(Map.of("trainers", List.of(Map.of(
                        "trainerId", second.getId(), "trainingTypes", List.of("GROUP")))))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        UUID id = UUID.fromString(request.get(0).path("id").asText());
        var pending = inbox(second);
        assertThat(pending.get(0).path("purpose").asText()).isEqualTo("PROFILE_CONFIRMATION");
        assertThat(pending.get(0).path("phone").asText()).isEqualTo(PHONE);
        mvc.perform(post("/api/trainer/access-requests/" + id + "/review").header("Authorization", bearer(first))
                .contentType("application/json").content("{\"approve\":true}")).andExpect(status().isForbidden());
        review(second, id, true);
        assertThat(inbox(second)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from user_trainer_links where student_id = ?", Integer.class,
                student.getId())).isEqualTo(2);
    }

    private String studentBody() throws Exception {
        return json.writeValueAsString(Map.of("phone", "89991234567", "surname", "Ivanov", "firstName", "Ivan", "patronymic", "Ivanovich"));
    }

    private void entry(String phone, String expected) throws Exception {
        mvc.perform(post("/api/auth/entry").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("phone", phone))))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.step").value(expected)).andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void registrationWaitsForTheChosenTrainerThenCreatesAccountLinkAndNormalLogin() throws Exception {
        String capability = register();
        assertThat(users.existsByPhone(PHONE)).isFalse();
        mvc.perform(get("/api/trainer/students/schedule-roster")).andExpect(status().isUnauthorized());
        var pending = response(mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", "89991234567", "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist()).andReturn().getResponse().getContentAsString());
        capability = pending.path("registration").path("capability").asText();
        mvc.perform(get("/api/auth/registration/trainers").header("X-Registration-Token", capability))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        assign(capability, first.getId());
        var inbox = inbox(first);
        UUID request = UUID.fromString(inbox.get(0).path("id").asText());
        assertThat(inbox.get(0).path("surname").asText()).isEqualTo("Ivanov");
        assertThat(inbox.get(0).path("phone").asText()).isEqualTo(PHONE);
        mvc.perform(post("/api/trainer/access-requests/" + request + "/review").header("Authorization", bearer(first))
                .contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/trainer/access-requests/" + request + "/review").header("Authorization", bearer(second))
                .contentType("application/json").content("{\"approve\":true}")).andExpect(status().isForbidden());
        review(first, request, true);
        review(first, request, true);
        mvc.perform(get("/api/auth/registration").header("X-Registration-Token", capability))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        var saved = users.findByIdWithRole(users.findByPhone(PHONE).orElseThrow().getId()).orElseThrow();
        assertThat(saved.isPhoneVerifiedByStaff()).isTrue();
        assertThat(saved.getRole().getCode()).isEqualTo("ATHLETE");
        assertThat(passwords.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        var profile = profiles.findByUserId(saved.getId()).orElseThrow();
        assertThat(profile.getSurname()).isEqualTo("Ivanov");
        assertThat(profile.isProfileCompleted()).isTrue();
        assertThat(inbox(first)).isEmpty();
        mvc.perform(get("/api/trainer/students/schedule-roster").header("Authorization", bearer(first)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(saved.getId().toString()))
                .andExpect(jsonPath("$[0].linked").value(true));
        var signedIn = response(mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("phone", PHONE, "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registration").doesNotExist())
                .andReturn().getResponse().getContentAsString());
        var claims = jwt.validateAndParse(signedIn.path("accessToken").asText());
        assertThat(jwt.getUserId(claims)).isEqualTo(saved.getId());
        assertThat(jwt.getRoles(claims)).containsExactly("ROLE_ATHLETE");
        mvc.perform(get("/api/trainer/access-requests").header("Authorization", "Bearer " + signedIn.path("accessToken").asText()))
                .andExpect(status().isForbidden());
        assertThat(users.count()).isEqualTo(3);
    }

    @Test
    void rejectionAllowsAnotherTrainerWithoutCreatingADuplicateAccount() throws Exception {
        String capability = register();
        assign(capability, first.getId());
        review(first, UUID.fromString(inbox(first).get(0).path("id").asText()), false);
        assertThat(users.existsByPhone(PHONE)).isFalse();
        var list = response(mvc.perform(get("/api/auth/registration/trainers").header("X-Registration-Token", capability))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(list.findValues("rejected").stream().filter(JsonNode::asBoolean).count()).isEqualTo(1);
        mvc.perform(post("/api/auth/registration/trainer").header("X-Registration-Token", capability).contentType("application/json")
                .content(json.writeValueAsString(Map.of("trainerId", first.getId())))).andExpect(status().isConflict());
        assign(capability, second.getId());
        review(second, UUID.fromString(inbox(second).get(0).path("id").asText()), true);
        assertThat(jdbc.queryForObject("select count(*) from user_trainer_links where trainer_id = ?", Long.class, second.getId())).isEqualTo(1);
        assertThat(users.count()).isEqualTo(3);
    }

    @Test
    void existingAccountCannotBeOverwrittenAndItsNormalLoginKeepsTheRole() throws Exception {
        var before = jdbc.queryForMap("select * from users where id = ?", first.getId());
        var body = registrationBody();
        body.put("phone", first.getPhone());
        mvc.perform(post("/api/auth/registration").contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PHONE_EXISTS"));
        assertThat(jdbc.queryForMap("select * from users where id = ?", first.getId())).isEqualTo(before);
        var signedIn = response(mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("phone", first.getPhone(), "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(jwt.getRoles(jwt.validateAndParse(signedIn.path("accessToken").asText()))).containsExactly("ROLE_COACH");
    }

    @Test
    void registrationRateLimitDoesNotCreateAccountsOrDuplicateMatchingRequests() throws Exception {
        for (int i = 0; i < 6; i++) register();
        mvc.perform(post("/api/auth/registration").contentType("application/json").content(json.writeValueAsString(registrationBody())))
                .andExpect(status().isTooManyRequests());
        assertThat(jdbc.queryForObject("select count(*) from web_access_attempts", Long.class)).isEqualTo(1);
        assertThat(users.count()).isEqualTo(2);
    }

    private String register() throws Exception {
        return response(mvc.perform(post("/api/auth/registration").contentType("application/json")
                        .content(json.writeValueAsString(registrationBody())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.view.status").value("OPEN"))
                .andReturn().getResponse().getContentAsString()).path("capability").asText();
    }

    @Test
    void recoveryIsDeliveredOnlyToTrainerAndPreservesTheAccountUntilRedeemed() throws Exception {
        var student = existingStudent();
        var before = stableUser(student.getId());
        var profile = jdbc.queryForMap("select * from profiles where user_id = ?", student.getId());
        var session = login(PASSWORD);
        requestRecovery(PHONE, first.getId());
        requestRecovery(PHONE, first.getId());
        assertThat(inbox(first).size()).isEqualTo(1);
        var item = inbox(first).get(0);
        assertThat(item.path("purpose").asText()).isEqualTo("RESET_PASSWORD");
        UUID requestId = UUID.fromString(item.path("id").asText());
        mvc.perform(post("/api/trainer/access-requests/" + requestId + "/review").header("Authorization", bearer(second))
                .contentType("application/json").content("{\"approve\":true}")).andExpect(status().isForbidden());
        var delivery = approveRecovery(requestId);
        String secret = delivery.path("temporaryPassword").asText();
        assertThat(secret).matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}");
        assertThat(users.findById(student.getId()).orElseThrow().getPasswordHash()).isEqualTo(student.getPasswordHash());
        mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", PHONE, "password", secret)))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/trainer/access-requests")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/password-recovery/complete").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", PHONE, "temporaryPassword", secret,
                        "password", secret, "passwordConfirmation", secret)))).andExpect(status().isBadRequest());
        redeem(PHONE, secret).andExpect(status().isNoContent());
        redeem(PHONE, secret).andExpect(status().isBadRequest());
        var after = users.findByIdWithRole(student.getId()).orElseThrow();
        assertThat(passwords.matches("Replacement-123", after.getPasswordHash())).isTrue();
        assertThat(after.getCredentialEpoch()).isEqualTo(student.getCredentialEpoch() + 1);
        assertThat(stableUser(student.getId())).isEqualTo(before);
        assertThat(jdbc.queryForMap("select * from profiles where user_id = ?", student.getId())).isEqualTo(profile);
        assertThat(users.count()).isEqualTo(3);
        assertThat(inbox(first)).isEmpty();
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + session.path("accessToken").asText()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").contentType("application/json")
                .content(json.writeValueAsString(Map.of("refreshToken", session.path("refreshToken").asText()))))
                .andExpect(status().is4xxClientError());
        assertThat(jwt.getUserId(jwt.validateAndParse(login("Replacement-123").path("accessToken").asText())))
                .isEqualTo(student.getId());
    }

    @Test
    void recoverySecretsAreBoundToThePhoneExpireAndAreRotatedOnTrainerReissue() throws Exception {
        var student = existingStudent();
        requestRecovery(PHONE, first.getId());
        UUID requestId = UUID.fromString(inbox(first).get(0).path("id").asText());
        String old = approveRecovery(requestId).path("temporaryPassword").asText();
        redeem(second.getPhone(), old).andExpect(status().isBadRequest());
        redeem(PHONE, "ABCD-EFGH-JKLM").andExpect(status().isBadRequest());
        String replacement = approveRecovery(requestId).path("temporaryPassword").asText();
        assertThat(replacement).isNotEqualTo(old);
        redeem(PHONE, old).andExpect(status().isBadRequest());
        jdbc.update("update web_access_recovery_codes set expires_at = now() - interval '1 minute'");
        redeem(PHONE, replacement).andExpect(status().isBadRequest());
        assertThat(users.findById(student.getId()).orElseThrow().getPasswordHash()).isEqualTo(student.getPasswordHash());
    }

    @Test
    void unknownPhoneUnrelatedTrainerAndRejectionNeverChangeCredentials() throws Exception {
        var student = existingStudent();
        requestRecovery("+79991111111", first.getId());
        requestRecovery(PHONE, second.getId());
        assertThat(inbox(first)).isEmpty();
        assertThat(inbox(second)).isEmpty();
        requestRecovery(PHONE, first.getId());
        review(first, UUID.fromString(inbox(first).get(0).path("id").asText()), false);
        assertThat(inbox(first)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from web_access_recovery_codes", Long.class)).isZero();
        assertThat(users.findById(student.getId()).orElseThrow().getPasswordHash()).isEqualTo(student.getPasswordHash());
    }

    @Test
    void changingCredentialsInvalidatesAPreviouslyIssuedRecoverySecret() throws Exception {
        var student = existingStudent();
        requestRecovery(PHONE, first.getId());
        String secret = approveRecovery(UUID.fromString(inbox(first).get(0).path("id").asText()))
                .path("temporaryPassword").asText();
        jdbc.update("update users set password_hash = ? where id = ?", passwords.encode("Already-changed-123"), student.getId());
        redeem(PHONE, secret).andExpect(status().isBadRequest());
        assertThat(passwords.matches("Already-changed-123", users.findById(student.getId()).orElseThrow().getPasswordHash())).isTrue();
    }

    @Test
    void repeatedRecoveryAttemptsAreRateLimited() throws Exception {
        existingStudent();
        for (int i = 0; i < 6; i++) requestRecovery(PHONE, first.getId());
        mvc.perform(post("/api/auth/password-recovery").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", PHONE, "trainerId", first.getId()))))
                .andExpect(status().isTooManyRequests());
        assertThat(inbox(first).size()).isEqualTo(1);
        for (int i = 0; i < 10; i++) redeem(PHONE, "WRONG-CODE").andExpect(status().isBadRequest());
        redeem(PHONE, "WRONG-CODE").andExpect(status().isTooManyRequests());
    }

    private UserEntity existingStudent() {
        var user = new UserEntity(); user.setPhone(PHONE); user.setRole(roles.findByCode("ATHLETE").orElseThrow());
        user.setStatus(UserStatus.ACTIVE); user.setPasswordHash(passwords.encode(PASSWORD)); users.saveAndFlush(user);
        var profile = new ProfileEntity(); profile.setUser(user); profile.setSurname("Existing");
        profile.setFirstName("Student"); profile.setPatronymic("Name"); profile.setProfileCompleted(true);
        profiles.saveAndFlush(profile);
        jdbc.update("insert into user_trainer_links (id, trainer_id, student_id) values (?, ?, ?)",
                UUID.randomUUID(), first.getId(), user.getId());
        return user;
    }

    private void requestRecovery(String phone, UUID trainerId) throws Exception {
        mvc.perform(post("/api/auth/password-recovery").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", phone, "trainerId", trainerId))))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
    }

    private JsonNode approveRecovery(UUID requestId) throws Exception {
        return response(mvc.perform(post("/api/trainer/access-requests/" + requestId + "/review")
                        .header("Authorization", bearer(first)).contentType("application/json").content("{\"approve\":true}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString());
    }

    private org.springframework.test.web.servlet.ResultActions redeem(String phone, String secret) throws Exception {
        return mvc.perform(post("/api/auth/password-recovery/complete").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", phone, "temporaryPassword", secret,
                        "password", "Replacement-123", "passwordConfirmation", "Replacement-123"))));
    }

    private JsonNode login(String password) throws Exception {
        return response(mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(json.writeValueAsString(Map.of("phone", PHONE, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private Map<String, Object> stableUser(UUID id) {
        var result = new TreeMap<>(jdbc.queryForMap("select * from users where id = ?", id));
        for (var column : List.of("password_hash", "credential_epoch", "version", "updated_at")) result.remove(column);
        return result;
    }

    private Map<String, String> registrationBody() {
        return new HashMap<>(Map.of("phone", PHONE, "password", PASSWORD, "passwordConfirmation", PASSWORD,
                "surname", "Ivanov", "firstName", "Ivan", "patronymic", "Ivanovich"));
    }

    private void assign(String capability, UUID trainer) throws Exception {
        mvc.perform(post("/api/auth/registration/trainer").header("X-Registration-Token", capability)
                        .contentType("application/json").content(json.writeValueAsString(Map.of("trainerId", trainer))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.trainerDecisions[0].status").value("PENDING"));
    }

    private JsonNode inbox(UserEntity trainer) throws Exception {
        return response(mvc.perform(get("/api/trainer/access-requests").header("Authorization", bearer(trainer)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void review(UserEntity trainer, UUID request, boolean approve) throws Exception {
        mvc.perform(post("/api/trainer/access-requests/" + request + "/review").header("Authorization", bearer(trainer))
                .contentType("application/json").content(json.writeValueAsString(Map.of("approve", approve))))
                .andExpect(status().isOk());
    }

    private String bearer(UserEntity user) {
        var current = users.findByIdWithRole(user.getId()).orElseThrow();
        return "Bearer " + jwt.generateUserAccessToken(current.getId(), List.of("ROLE_" + current.getRole().getCode()), current.getCredentialEpoch());
    }

    private UserEntity trainer(String phone, String surname) {
        var user = new UserEntity();
        user.setPhone(phone); user.setRole(roles.findByCode("COACH").orElseThrow()); user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash(passwords.encode(PASSWORD)); users.saveAndFlush(user);
        var profile = new ProfileEntity(); profile.setUser(user); profile.setSurname(surname);
        profile.setFirstName("Trainer"); profile.setPatronymic("Name"); profile.setProfileCompleted(true);
        profiles.saveAndFlush(profile);
        return user;
    }

    private JsonNode response(String value) throws Exception { return json.readTree(value); }
    private static String url() { return System.getenv("ROUND13_MIGRATION_TEST_URL"); }
    private static String username() { return System.getenv().getOrDefault("ROUND13_MIGRATION_TEST_USER", "round13_test"); }
    private static String password() { return System.getenv().getOrDefault("ROUND13_MIGRATION_TEST_PASSWORD", "round13_test"); }

    @Configuration(proxyBeanMethods = false)
    @Profile("trainer-registration-test")
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = UserEntity.class)
    @EnableJpaRepositories(basePackages = {"com.round13.backend.module.user.repo", "com.round13.backend.module.profile.repo",
            "com.round13.backend.module.auth.repo", "com.round13.backend.module.members.repo", "com.round13.backend.module.verification.repo"})
    @Import({SecurityConfig.class, PasswordEncoderConfig.class, AuthController.class, AuthService.class,
            RefreshTokenService.class, TokenHashService.class, RussianPhoneNormalizer.class, ProfileAccessService.class,
            ProfileServiceUtil.class, GlobalExceptionHandler.class, JwtService.class, JwtClaimsValidator.class,
            RegistrationController.class, TrainerAccessController.class, WebAccessService.class, TrainerAccessService.class,
            AccessAttemptRepository.class, TrainerAccessRequestRepository.class, AccessCapability.class, AccessRateLimiter.class,
            PasswordRecoveryController.class, PasswordRecoveryService.class, RecoveryCodeRepository.class, TrainerAccessPolicy.class,
            TrainerRosterController.class, TrainerRosterService.class, TrainerStudentRegistration.class, TrainerInboxService.class,
            StudentVerificationService.class, StudentVerificationController.class, FirstPasswordController.class,
            FirstPasswordService.class, PhoneEntryController.class, PhoneEntryService.class})
    static class Application {
        @Bean RefreshTokenMapper refreshTokenMapper() { return Mappers.getMapper(RefreshTokenMapper.class); }
        @Bean UserTrainerLinkMapper userTrainerLinkMapper() { return Mappers.getMapper(UserTrainerLinkMapper.class); }
    }
}
