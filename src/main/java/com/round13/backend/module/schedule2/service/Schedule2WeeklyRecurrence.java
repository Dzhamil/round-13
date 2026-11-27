package com.round13.backend.module.schedule2.service;

import com.round13.backend.domain.TrainingParticipantEntity;
import com.round13.backend.domain.TrainingSessionEntity;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** A weekly rule has no end date. Sessions are materialized for the requested calendar window. */
@Service
@RequiredArgsConstructor
public class Schedule2WeeklyRecurrence {
    private static final ZoneId CLUB_ZONE = ZoneId.of("Europe/Moscow");
    private final TrainingSessionRepository sessions;
    private final TrainingParticipantRepository participants;
    private final TrainerRosterService roster;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean extendTrainer(UUID trainerId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный диапазон календаря");
        }
        if (sessions.findWeeklyAnchors(trainerId).isEmpty()) return false;
        roster.lockTrainer(trainerId);
        return extendLocked(trainerId, from, to);
    }

    @Transactional(readOnly = true)
    public List<UUID> trainersForStudent(UUID studentId) {
        return sessions.findWeeklyTrainersForStudent(studentId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean extendLocked(UUID trainerId, LocalDate from, LocalDate to) {
        var anchors = sessions.findWeeklyAnchors(trainerId);
        if (anchors.isEmpty()) return false;
        var occupied = sessions.findSchedule2ByCoach(trainerId, from.atStartOfDay(CLUB_ZONE).toOffsetDateTime(),
                        to.plusDays(1).atStartOfDay(CLUB_ZONE).toOffsetDateTime()).stream()
                .map(session -> new Occurrence(session.getScheduleSeriesId(), session.getStartTime().toInstant()))
                .collect(Collectors.toSet());
        Map<UUID, List<TrainingParticipantEntity>> members = new HashMap<>();
        var anchorIds = anchors.stream().map(TrainingSessionEntity::getId).toList();
        for (int start = 0; start < anchorIds.size(); start += 500) {
            for (var member : participants.findBySession_IdIn(anchorIds.subList(start, Math.min(start + 500, anchorIds.size())))) {
                members.computeIfAbsent(member.getSession().getId(), ignored -> new ArrayList<>()).add(member);
            }
        }
        List<TrainingSessionEntity> created = new ArrayList<>();
        Map<UUID, List<TrainingParticipantEntity>> templates = new HashMap<>();
        for (var anchor : anchors) {
            var first = anchor.getStartTime().atZoneSameInstant(CLUB_ZONE).toLocalDateTime();
            for (var date : dates(first, from, to)) {
                var at = date.atZone(CLUB_ZONE).toOffsetDateTime();
                if (occupied.contains(new Occurrence(anchor.getScheduleSeriesId(), at.toInstant()))) continue;
                var next = new TrainingSessionEntity();
                next.setCoach(anchor.getCoach());
                next.setSchedule2Enabled(true);
                next.setScheduleSeriesId(anchor.getScheduleSeriesId());
                next.setTitle(anchor.getTitle());
                next.setType(anchor.getType());
                next.setStartTime(at);
                next.setDurationMinutes(anchor.getDurationMinutes());
                next.setPricePerPersonKopecks(anchor.getPricePerPersonKopecks());
                next.setTimezone(anchor.getTimezone());
                next.setLocation(anchor.getLocation());
                next.setSheetProjectionPending(true);
                created.add(next);
            }
            templates.put(anchor.getScheduleSeriesId(), members.getOrDefault(anchor.getId(), List.of()));
        }
        if (created.isEmpty()) return false;
        sessions.saveAll(created);
        List<TrainingParticipantEntity> rows = new ArrayList<>();
        for (var session : created) {
            for (var member : templates.get(session.getScheduleSeriesId())) {
                var row = new TrainingParticipantEntity();
                row.setSession(session);
                row.setUser(member.getUser());
                rows.add(row);
            }
        }
        participants.saveAll(rows);
        return true;
    }

    static List<LocalDateTime> dates(LocalDateTime first, LocalDate from, LocalDate to) {
        long days = Math.max(0, ChronoUnit.DAYS.between(first.toLocalDate(), from));
        var cursor = first.plusWeeks((days + 6) / 7);
        List<LocalDateTime> dates = new ArrayList<>();
        for (; !cursor.toLocalDate().isAfter(to); cursor = cursor.plusWeeks(1)) dates.add(cursor);
        return List.copyOf(dates);
    }

    private record Occurrence(UUID seriesId, Instant start) {}
}
