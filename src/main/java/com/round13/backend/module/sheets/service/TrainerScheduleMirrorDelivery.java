package com.round13.backend.module.sheets.service;

import com.round13.backend.domain.UserEntity;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.user.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;

import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class TrainerScheduleMirrorDelivery {
    public record Result(int written, int failed) {}
    private final TrainerScheduleMirror mirror;
    private final TrainingSessionRepository sessions;
    private final UserRepository users;

    public boolean deliver(UUID trainerId) {
        return deliver(trainerId, false);
    }

    @EventListener(ApplicationReadyEvent.class)
    public Result rebuildAll() {
        int written = 0;
        int failed = 0;
        for (var trainer : users.findTrainerMirrorCandidates().stream()
                .filter(user -> !user.isDeleted() && !user.isBlocked()).map(UserEntity::getId).toList()) {
            if (deliver(trainer, true)) written++; else failed++;
        }
        return new Result(written, failed);
    }

    @Scheduled(cron = "0 */30 * * * *", zone = "Europe/Moscow")
    public void deliverPending() {
        sessions.findScheduleMirrorPendingTrainers().forEach(this::deliver);
    }

    private boolean deliver(UUID trainerId, boolean force) {
        try {
            mirror.write(trainerId, force);
            return true;
        } catch (RuntimeException ex) {
            log.warn("Schedule projection failed; database data retained: trainer={}", trainerId, ex);
            return false;
        }
    }
}
