package com.round13.backend.module.auth.access;

import com.round13.backend.domain.ProfileEntity;
import com.round13.backend.domain.UserEntity;
import com.round13.backend.module.auth.phone.PhoneVerificationGateway.Purpose;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import static com.round13.backend.module.auth.access.TrainerAccessRequestRepository.Status;

@Service
@RequiredArgsConstructor
public class TrainerAccessService {
    public record Trainer(UUID id, String name, boolean rejected) {}
    public record Review(UUID id, String surname, String firstName, String patronymic, String phone, String purpose, String status) {}

    private final UserRepository users;
    private final ProfileRepository profiles;
    private final TrainerAccessPolicy policy;
    private final AccessAttemptRepository attempts;
    private final TrainerAccessRequestRepository requests;
    private final AccessCapability capabilities;
    private final WebAccessService access;
    private final PasswordRecoveryService recovery;

    @Transactional(readOnly = true)
    public List<Trainer> activeTrainers() {
        return users.findTrainerMirrorCandidates().stream().filter(TrainerAccessPolicy::active)
                .map(trainer -> new Trainer(trainer.getId(), displayName(trainer), false))
                .sorted(Comparator.comparing(Trainer::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Trainer::id)).toList();
    }

    @Transactional
    public List<Trainer> trainers(String token) {
        var attempt = capabilities.lock(token);
        var history = requests.history(attempt.id());
        return users.findTrainerMirrorCandidates().stream()
                .filter(trainer -> eligible(trainer, attempt))
                .map(trainer -> new Trainer(trainer.getId(), displayName(trainer),
                        history.stream().anyMatch(request -> request.trainerId().equals(trainer.getId())
                                && request.status() == Status.REJECTED)))
                .sorted(Comparator.comparing(Trainer::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Trainer::id))
                .toList();
    }

    @Transactional
    public void assign(String token, UUID trainerId) {
        var attempt = capabilities.lock(token);
        requireOpen(attempt);
        var trainer = users.findByIdWithRole(trainerId).orElseThrow(TrainerAccessService::forbidden);
        if (!eligible(trainer, attempt)) {
            throw forbidden();
        }
        var previous = requests.history(attempt.id());
        if (previous.stream().anyMatch(request -> request.trainerId().equals(trainerId)
                && request.status() == Status.PENDING)) {
            return;
        }
        if (previous.stream().anyMatch(request -> request.trainerId().equals(trainerId)
                && request.status() == Status.REJECTED) || previous.size() >= 10) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Выберите другого тренера");
        }
        requests.resolvePending(attempt.id(), Status.SUPERSEDED);
        requests.insert(UUID.randomUUID(), attempt.id(), trainerId);
    }

    @Transactional(readOnly = true)
    public List<Review> incoming(UUID trainerId) {
        requireTrainer(trainerId);
        return requests.incoming(trainerId);
    }

    @Transactional
    public PasswordRecoveryService.Delivery review(UUID trainerId, UUID requestId, boolean approve) {
        var reference = requests.addressed(requestId, trainerId).orElseThrow(TrainerAccessService::forbidden);
        var attempt = attempts.lock(reference.attemptId()).orElseThrow(TrainerAccessService::forbidden);
        var trainer = users.findByIdForUpdate(trainerId).orElseThrow(TrainerAccessService::forbidden);
        if (!eligible(trainer, attempt)) {
            throw forbidden();
        }
        var current = requests.addressed(requestId, trainerId).orElseThrow(TrainerAccessService::forbidden);
        if (current.status() != Status.PENDING) {
            if (approve && current.status() == Status.APPROVED && attempt.purpose() == Purpose.RESET_PASSWORD
                    && attempt.status() == AccessAttempt.Status.VERIFIED) return recovery.issue(attempt, requestId);
            return PasswordRecoveryService.Delivery.none();
        }
        requireOpen(attempt);
        if (!attempt.expiresAt().isAfter(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.GONE, "Срок заявки истёк");
        }
        requests.resolvePending(attempt.id(), approve ? Status.APPROVED : Status.REJECTED);
        if (approve) {
            attempts.verify(attempt.id(), AccessAttempt.Method.TRAINER, requestId);
            if (attempt.purpose() == Purpose.RESET_PASSWORD) return recovery.issue(attempt, requestId);
            access.completeVerified(attempt.id());
        }
        return PasswordRecoveryService.Delivery.none();
    }

    private boolean eligible(UserEntity trainer, AccessAttempt attempt) {
        return policy.eligible(trainer, attempt.userId());
    }

    private void requireTrainer(UUID trainerId) {
        if (users.findByIdWithRole(trainerId).filter(TrainerAccessPolicy::active).isEmpty()) {
            throw forbidden();
        }
    }

    private String displayName(UserEntity trainer) {
        return profiles.findByUserId(trainer.getId()).map(this::name)
                .filter(value -> !value.isBlank())
                .orElseGet(() -> Objects.toString(trainer.getNickname(), "Тренер"));
    }

    private String name(ProfileEntity profile) {
        String name = Stream.of(profile.getSurname(), profile.getFirstName(), profile.getPatronymic())
                .filter(Objects::nonNull).filter(value -> !value.isBlank())
                .reduce((first, next) -> first + " " + next).orElse("");
        return name.isBlank() ? Objects.toString(profile.getFullName(), "") : name;
    }

    private static void requireOpen(AccessAttempt attempt) {
        if (attempt.status() != AccessAttempt.Status.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Заявка уже закрыта");
        }
    }

    private static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Заявка недоступна тренеру");
    }
}
