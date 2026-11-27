package com.round13.backend.module.sheets.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.profile.service.ProfileDisplayName;
import com.round13.backend.module.sheets.repo.GoogleSheetSpaceRepository;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import com.round13.backend.module.user.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainerScheduleMirror {
    private static final Set<String> SHARED_TABS = Set.of("тренеры", "участники", "реестр",
            "все пользователи", "справочник тренеров", "__round13templates");
    private final GoogleSheetSpaceRepository spaces;
    private final GoogleSheetsGateway gateway;
    private final GoogleSheetDataParser parser;
    private final UserRepository users;
    private final ProfileRepository profiles;
    private final TrainingSessionRepository sessions;
    private final TrainingParticipantRepository participants;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(UUID trainerId, boolean force) {
        var trainer = users.findByIdForUpdate(trainerId).orElseThrow();
        if (!trainer.isTrainer() || trainer.isDeleted() || trainer.isBlocked()) return;
        var trainings = sessions.findScheduleMirrorSessions(trainerId);
        if (!force && trainings.stream().noneMatch(TrainingSessionEntity::isSheetProjectionPending)) return;
        var space = spaces.findActiveForUpdate().orElseThrow(() -> new IllegalStateException("Не настроена Google-таблица"));
        var bySession = participantRows(trainings);
        Map<UUID, UserEntity> people = new HashMap<>();
        people.put(trainerId, trainer);
        bySession.values().forEach(rows -> rows.forEach(row -> people.put(row.getUser().getId(), row.getUser())));
        var names = displayNames(people);
        var title = personalTab(space, trainerId, names.apply(trainerId));
        var plan = TrainerScheduleSheetPlan.from(names.apply(trainerId), trainings, bySession, names);
        gateway.writeTrainerSchedule(space, title, plan);
        var now = OffsetDateTime.now();
        for (var training : trainings) {
            training.setSheetProjectionPending(false);
            if (training.getAttendanceSheetSyncStatus() == AttendanceSheetSyncStatus.NOT_SYNCED) {
                training.setAttendanceSheetSyncStatus(AttendanceSheetSyncStatus.SYNCED);
                training.setAttendanceSheetSyncAttemptedAt(now);
                training.setAttendanceSheetSyncedAt(now);
            }
        }
    }

    private String personalTab(GoogleSheetSpaceEntity space, UUID trainerId, String name) {
        var directory = parser.activeTrainers(gateway.readRows(space, "'Тренеры'!A:Z"));
        var matches = directory.stream().filter(row -> row.userId().equalsIgnoreCase(trainerId.toString())).toList();
        if (matches.size() > 1) throw new IllegalArgumentException("В таблице несколько строк этого тренера");
        String reference = matches.isEmpty() ? "" : matches.getFirst().scheduleSheet();
        if (reference.isBlank()) reference = gateway.ensureTrainerSpace(space, name, trainerId.toString());
        var targetId = TrainerSheetReference.sheetId(reference, space.getSpreadsheetId());
        var target = targetId.isPresent() ? gateway.sheetTitleById(space, targetId.getAsInt()) : reference;
        if (target.isBlank() || SHARED_TABS.contains(target.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("У тренера не указана отдельная личная вкладка");
        }
        for (var row : directory) {
            if (row.userId().equalsIgnoreCase(trainerId.toString()) || row.scheduleSheet().isBlank()) continue;
            OptionalInt other;
            try { other = TrainerSheetReference.sheetId(row.scheduleSheet(), space.getSpreadsheetId()); }
            catch (IllegalArgumentException ex) { continue; }
            if ((targetId.isPresent() && targetId.equals(other))
                    || target.equalsIgnoreCase(row.scheduleSheet())) {
                throw new IllegalArgumentException("Личная вкладка указана у двух тренеров");
            }
        }
        return target;
    }

    private Map<UUID, List<TrainingParticipantEntity>> participantRows(List<TrainingSessionEntity> trainings) {
        Map<UUID, List<TrainingParticipantEntity>> result = new HashMap<>();
        var ids = trainings.stream().map(TrainingSessionEntity::getId).toList();
        for (int start = 0; start < ids.size(); start += 500) {
            for (var row : participants.findBySession_IdIn(ids.subList(start, Math.min(start + 500, ids.size())))) {
                result.computeIfAbsent(row.getSession().getId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        return result;
    }

    private Function<UUID, String> displayNames(Map<UUID, UserEntity> people) {
        Map<UUID, ProfileEntity> byId = new HashMap<>();
        var ids = List.copyOf(people.keySet());
        for (int start = 0; start < ids.size(); start += 500) {
            byId.putAll(profiles.findByUserIdIn(ids.subList(start, Math.min(start + 500, ids.size()))).stream()
                    .collect(Collectors.toMap(profile -> profile.getUser().getId(), Function.identity())));
        }
        return id -> ProfileDisplayName.resolve(byId.get(id), people.get(id).getNickname(),
                "Участник " + id.toString().substring(0, 8));
    }
}
