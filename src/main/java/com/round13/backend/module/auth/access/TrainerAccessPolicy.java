package com.round13.backend.module.auth.access;

import com.round13.backend.domain.UserEntity;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
class TrainerAccessPolicy {
    private final UserTrainerLinkRepository links;

    boolean eligible(UserEntity trainer, UUID studentId) {
        if (!active(trainer) || trainer.getId().equals(studentId)) return false;
        return studentId == null || "ADMIN".equals(trainer.getRole().getCode())
                || links.existsByTrainerIdAndStudentId(trainer.getId(), studentId);
    }

    static boolean active(UserEntity trainer) {
        return trainer.isTrainer() && !trainer.isBlocked() && !trainer.isDeleted();
    }
}
