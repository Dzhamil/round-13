package com.round13.backend.module.schedule2.service;

import com.round13.backend.domain.TrainingParticipantEntity;
import com.round13.backend.domain.TrainingSessionEntity;
import com.round13.backend.domain.TrainingType;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.schedule2.dto.Schedule2Dtos.CreateTrainingRequest;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class Schedule2TrainingCommand {
    private static final ZoneId CLUB_ZONE = ZoneId.of("Europe/Moscow");
    private final TrainerRosterService roster;
    private final TrainingSessionRepository sessions;
    private final TrainingParticipantRepository participants;
    private final Schedule2WeeklyRecurrence recurrence;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UUID save(UUID trainerId, CreateTrainingRequest request) {
        var coach = roster.lockTrainer(trainerId);
        var existing = sessions.findByCoach_IdAndScheduleSeriesIdOrderByStartTimeAsc(trainerId, request.requestId());
        if (!existing.isEmpty()) return existing.getFirst().getId();
        if (request.type() != TrainingType.GROUP && request.type() != TrainingType.PERSONAL) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите групповую или персональную тренировку");
        }
        if (request.type() == TrainingType.PERSONAL && request.studentIds().size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Для персональной тренировки нужен один ученик");
        }
        if (!request.start().isAfter(LocalDateTime.now(CLUB_ZONE))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите будущую дату тренировки");
        }
        var students = roster.trainingStudents(trainerId, request.studentIds());
        var session = new TrainingSessionEntity();
        session.setSchedule2Enabled(true);
        session.setScheduleSeriesId(request.requestId());
        session.setWeeklyRepeatAnchor(request.repeatWeekly());
        session.setSheetProjectionPending(true);
        session.setCoach(coach);
        session.setTitle(request.title().trim());
        session.setType(request.type());
        session.setStartTime(request.start().atZone(CLUB_ZONE).toOffsetDateTime());
        session.setDurationMinutes(request.durationMinutes());
        session.setPricePerPersonKopecks(request.pricePerPersonKopecks());
        sessions.save(session);
        participants.saveAll(students.stream().map(student -> {
            var participant = new TrainingParticipantEntity();
            participant.setSession(session);
            participant.setUser(student);
            return participant;
        }).toList());
        if (request.repeatWeekly()) recurrence.extendLocked(trainerId, request.start().toLocalDate(),
                request.start().toLocalDate().plusDays(35));
        return session.getId();
    }
}
