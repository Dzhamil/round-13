package com.round13.backend.module.auth.access;

import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.domain.UserStatus;
import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.auth.phone.PhoneVerificationGateway.Purpose;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.RoleRepository;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.shared.phone.RussianPhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WebAccessService {
    public record Start(String phone, String password, String passwordConfirmation,
                        String surname, String firstName, String patronymic) {}
    public record Started(String capability, View view) {}
    public record Decision(UUID trainerId, String status) {}
    public record View(String status, OffsetDateTime expiresAt, List<Decision> trainerDecisions) {}

    private final AccessAttemptRepository attempts;
    private final TrainerAccessRequestRepository requests;
    private final UserRepository users;
    private final ProfileRepository profiles;
    private final RoleRepository roles;
    private final UserTrainerLinkRepository links;
    private final UserTrainerLinkMapper linkMapper;
    private final RussianPhoneNormalizer numbers;
    private final PasswordEncoder passwords;
    private final AccessCapability capabilities;
    private final AccessRateLimiter rateLimiter;

    @Transactional
    public Started register(Start command, String origin) {
        String phone = numbers.normalize(command.phone())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PHONE_FORMAT));
        rateLimiter.acquire(AccessRateLimiter.Action.ATTEMPT, phone, origin);
        validatePassword(command);
        var name = new AccessAttempt.Name(namePart(command.surname()), namePart(command.firstName()),
                namePart(command.patronymic()));
        attempts.lockNumber(phone);
        if (users.existsByPhone(phone)) throw new BusinessException(ErrorCode.PHONE_EXISTS);
        var previous = attempts.resumable(phone);
        for (var candidate : previous) {
            if (candidate.purpose() == Purpose.REGISTER && candidate.name().equals(name)
                    && passwords.matches(command.password(), candidate.passwordHash())) {
                return resumeAttempt(candidate);
            }
        }
        if (previous.size() >= 5) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Дождитесь завершения предыдущей заявки");
        UUID id = UUID.randomUUID();
        String capability = capabilities.issue(id);
        var attempt = new AccessAttempt(id, UUID.randomUUID(), Purpose.REGISTER, null, null, phone, name,
                passwords.encode(command.password()), AccessAttempt.Status.OPEN, null, null, null,
                OffsetDateTime.now().plusHours(24));
        attempts.insert(attempt, capabilities.hash(capability));
        return new Started(capability, view(attempt));
    }

    @Transactional
    public Started resume(String phone, String password) {
        attempts.lockNumber(phone);
        for (var candidate : attempts.resumable(phone)) {
            if (candidate.purpose() == Purpose.REGISTER && passwords.matches(password, candidate.passwordHash())) {
                return resumeAttempt(candidate);
            }
        }
        throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
    }

    @Transactional
    public View status(String token) {
        return view(capabilities.lock(token));
    }

    @Transactional
    public void completeVerified(UUID id) {
        var attempt = attempts.lock(id).orElseThrow(WebAccessService::conflict);
        if (attempt.status() == AccessAttempt.Status.COMPLETED) return;
        if (attempt.status() != AccessAttempt.Status.VERIFIED || attempt.purpose() != Purpose.REGISTER
                || !attempt.expiresAt().isAfter(OffsetDateTime.now())) throw conflict();
        if (users.existsByPhone(attempt.phone())) throw conflict();
        var user = new UserEntity();
        user.setPhone(attempt.phone());
        user.setRole(roles.findByCode("ATHLETE").orElseThrow());
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash(attempt.passwordHash());
        user.setPhoneVerifiedByStaff(attempt.method() == AccessAttempt.Method.TRAINER);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException duplicate) {
            throw conflict();
        }
        var profile = new ProfileEntity();
        profile.setUser(user);
        profile.setSurname(attempt.name().surname());
        profile.setFirstName(attempt.name().firstName());
        profile.setPatronymic(attempt.name().patronymic());
        profile.setFullName(String.join(" ", attempt.name().surname(), attempt.name().firstName(), attempt.name().patronymic()));
        profile.setProfileCompleted(true);
        profiles.save(profile);
        UUID trainerId = requests.history(attempt.id()).stream()
                .filter(request -> request.id().equals(attempt.proofId())).findFirst().orElseThrow().trainerId();
        links.save(linkMapper.create(trainerId, user.getId()));
        attempts.complete(attempt.id(), user.getId());
    }

    private Started resumeAttempt(AccessAttempt reference) {
        var attempt = attempts.lock(reference.id()).orElseThrow(WebAccessService::conflict);
        if (attempt.status() != AccessAttempt.Status.OPEN && attempt.status() != AccessAttempt.Status.VERIFIED) throw conflict();
        String token = capabilities.issue(attempt.id());
        attempts.rotateCapability(attempt.id(), capabilities.hash(token));
        return new Started(token, view(attempt));
    }

    private View view(AccessAttempt attempt) {
        return new View(attempt.status().name(), attempt.expiresAt(), requests.history(attempt.id()).stream()
                .map(request -> new Decision(request.trainerId(), request.status().name())).toList());
    }

    private static String namePart(String value) {
        if (value == null || value.isBlank() || value.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Проверьте фамилию, имя и отчество");
        }
        return value.strip();
    }

    private static void validatePassword(Start command) {
        String password = command.password();
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!password.equals(command.passwordConfirmation())) {
            throw new BusinessException(ErrorCode.PASSWORD_CONFIRMATION_MISMATCH);
        }
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Операция недоступна. Проверьте данные для входа.");
    }
}
