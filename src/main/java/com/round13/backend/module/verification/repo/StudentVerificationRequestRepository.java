package com.round13.backend.module.verification.repo;

import com.round13.backend.domain.StudentVerificationRequestEntity;
import com.round13.backend.domain.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentVerificationRequestRepository extends JpaRepository<StudentVerificationRequestEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StudentVerificationRequestEntity r where r.id = :id")
    Optional<StudentVerificationRequestEntity> findByIdForUpdate(UUID id);
    Optional<StudentVerificationRequestEntity> findByStudentIdAndTrainerId(UUID studentId, UUID trainerId);
    List<StudentVerificationRequestEntity> findByStudentIdAndTrainerIdIn(UUID studentId, List<UUID> trainerIds);
    List<StudentVerificationRequestEntity> findByStudentIdOrderByCreatedAtDesc(UUID studentId);
    List<StudentVerificationRequestEntity> findByTrainerIdAndStatusOrderByCreatedAtAsc(UUID trainerId, VerificationStatus status);
}
