package com.round13.backend.module.info.repo;

import com.round13.backend.domain.TrainingSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Репозиторий тренировочных сессий для расписания и персональных тренировок.
 */
public interface TrainingSessionRepository extends JpaRepository<TrainingSessionEntity, UUID> {
    List<TrainingSessionEntity> findByCoach_IdAndScheduleSeriesIdOrderByStartTimeAsc(UUID coachId, UUID seriesId);

    @Query("""
            select s from TrainingSessionEntity s join fetch s.coach
            where s.schedule2Enabled = true and s.scheduleActive = true and s.weeklyRepeatAnchor = true
              and s.coach.id = :trainerId
            """)
    List<TrainingSessionEntity> findWeeklyAnchors(UUID trainerId);

    @Query("""
            select distinct s.coach.id from TrainingSessionEntity s
            where s.schedule2Enabled = true and s.scheduleActive = true and s.weeklyRepeatAnchor = true
            """)
    List<UUID> findWeeklyTrainers();

    @Query("""
            select distinct s.coach.id from TrainingSessionEntity s
            where s.schedule2Enabled = true and s.scheduleActive = true and s.weeklyRepeatAnchor = true
              and exists (select 1 from TrainingParticipantEntity p where p.session = s and p.user.id = :studentId)
            """)
    List<UUID> findWeeklyTrainersForStudent(UUID studentId);
    @Query("""
            select s from TrainingSessionEntity s
            where s.schedule2Enabled = true and s.scheduleActive = true and s.coach.id = :trainerId
            order by s.startTime, s.id
            """)
    List<TrainingSessionEntity> findScheduleMirrorSessions(UUID trainerId);

    @Query("""
            select distinct s.coach.id from TrainingSessionEntity s
            where s.schedule2Enabled = true and s.scheduleActive = true and s.sheetProjectionPending = true
              and s.coach.trainer = true
            """)
    List<UUID> findScheduleMirrorPendingTrainers();


    @Query("""
            select distinct s from TrainingSessionEntity s
            left join fetch s.coach c
            where s.schedule2Enabled = true and s.scheduleActive = true and c.id = :coachId
              and s.startTime >= :from and s.startTime < :to
            order by s.startTime asc
            """)
    List<TrainingSessionEntity> findSchedule2ByCoach(
            @Param("coachId") UUID coachId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

    @Query("""
            select s from TrainingSessionEntity s
            join fetch s.coach
            where s.schedule2Enabled = true and s.scheduleActive = true
              and s.startTime >= :from and s.startTime < :to
              and exists (
                  select 1 from TrainingParticipantEntity p
                  where p.session = s and p.user.id = :studentId
              )
            order by s.startTime asc
            """)
    List<TrainingSessionEntity> findSchedule2ByStudent(
            @Param("studentId") UUID studentId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

    @Query("""
            select s from TrainingSessionEntity s left join fetch s.coach c
            where s.id = :id and s.schedule2Enabled = true and s.scheduleActive = true
            """)
    java.util.Optional<TrainingSessionEntity> findSchedule2ById(@Param("id") UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TrainingSessionEntity s where s.id = :id and s.schedule2Enabled = true and s.scheduleActive = true")
    java.util.Optional<TrainingSessionEntity> findSchedule2ForUpdate(@Param("id") UUID id);
}
