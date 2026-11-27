package com.round13.backend.module.sheets.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.sheets.repo.GoogleSheetSpaceRepository;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import com.round13.backend.module.user.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainerScheduleMirrorTest {
    final GoogleSheetsGateway gateway = mock(GoogleSheetsGateway.class);
    final GoogleSheetSpaceRepository spaces = mock(GoogleSheetSpaceRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final TrainingSessionRepository sessions = mock(TrainingSessionRepository.class);
    final TrainingParticipantRepository participants = mock(TrainingParticipantRepository.class);
    final TrainerScheduleMirror mirror = new TrainerScheduleMirror(spaces, gateway, new GoogleSheetDataParser(), users,
            mock(ProfileRepository.class), sessions, participants);
    final GoogleSheetSpaceEntity space = new GoogleSheetSpaceEntity();
    final UserEntity coach = user("Coach");
    final UserEntity pupil = user("Student");

    @Test
    void writesOneDatabaseSnapshotAndKeepsMarksSeparateByDate() {
        directory("Personal");
        var seriesId = UUID.randomUUID();
        var first = session(seriesId, "2026-11-18T18:00:00+03:00");
        var second = session(seriesId, "2026-11-25T18:00:00+03:00");
        when(sessions.findScheduleMirrorSessions(coach.getId())).thenReturn(List.of(first, second));
        when(participants.findBySession_IdIn(any())).thenReturn(List.of(mark(first, true, false), mark(second, false, true)));

        mirror.write(coach.getId(), false);

        var capture = ArgumentCaptor.forClass(TrainerScheduleSheetPlan.class);
        verify(gateway).writeTrainerSchedule(eq(space), eq("Personal"), capture.capture());
        var plan = capture.getValue();
        assertThat(plan.links()).hasSize(1);
        assertThat(plan.rows().get(3)).contains("Group", 900.5);
        assertThat(plan.rows()).contains(List.of("", "№", "Ученик", "18.11.2026 18:00–19:00 (МСК)", "", "25.11.2026 18:00–19:00 (МСК)", ""),
                List.of("", "Тренер", "", "Coach"), List.of("", "Вид тренировки", "", "Групповая"),
                List.of("", "Длительность, мин", "", 60), List.of("", "Место", "", "Место не указано"),
                List.of("", "Стоимость за человека, ₽", "", 900.5), List.of("", "Учеников в группе", "", 1),
                List.of("", 1, "Student", true, false, false, true));
        var block = plan.blocks().getFirst();
        assertThat(plan.rows().get(block.firstRow())).isEqualTo(List.of("", "Тренировка ID 1 · Group"));
        assertThat(plan.rows().get(block.dateRow()).get(3)).isEqualTo("18.11.2026 18:00–19:00 (МСК)");
        verify(gateway).readRows(space, "'Тренеры'!A:Z");
        verifyNoMoreInteractions(gateway);
        assertThat(first.isSheetProjectionPending()).isFalse();
        assertThat(second.getAttendanceSheetSyncStatus()).isEqualTo(AttendanceSheetSyncStatus.SYNCED);
    }

    @Test
    void failedWriteLeavesPendingAndCanRetry() {
        directory("Personal");
        var training = session(UUID.randomUUID(), "2026-11-18T18:00:00+03:00");
        when(sessions.findScheduleMirrorSessions(coach.getId())).thenReturn(List.of(training));
        doThrow(new IllegalStateException("Google unavailable")).doNothing()
                .when(gateway).writeTrainerSchedule(eq(space), eq("Personal"), any());
        var delivery = new TrainerScheduleMirrorDelivery(mirror, sessions, users);
        assertThat(delivery.deliver(coach.getId())).isFalse();
        assertThat(training.isSheetProjectionPending()).isTrue();
        assertThat(training.getAttendanceSheetSyncStatus()).isEqualTo(AttendanceSheetSyncStatus.NOT_SYNCED);
        assertThat(delivery.deliver(coach.getId())).isTrue();
        assertThat(training.isSheetProjectionPending()).isFalse();
    }

    @Test
    void refusesToOverwriteASharedTab() {
        directory("Участники");
        when(sessions.findScheduleMirrorSessions(coach.getId())).thenReturn(List.of(session(UUID.randomUUID(), "2026-11-18T18:00:00+03:00")));
        assertThatThrownBy(() -> mirror.write(coach.getId(), false)).isInstanceOf(IllegalArgumentException.class);
        verify(gateway, never()).writeTrainerSchedule(any(), any(), any());
    }

    private void directory(String reference) {
        coach.setTrainer(true);
        space.setSpreadsheetId("mirror");
        when(users.findByIdForUpdate(coach.getId())).thenReturn(Optional.of(coach));
        when(spaces.findActiveForUpdate()).thenReturn(Optional.of(space));
        when(gateway.readRows(space, "'Тренеры'!A:Z")).thenReturn(List.of(
                List.of("user_id", "Личный лист", "Активен"), List.of(coach.getId().toString(), reference, "Да")));
    }

    private UserEntity user(String name) {
        var user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setNickname(name);
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }

    private TrainingSessionEntity session(UUID seriesId, String at) {
        var session = new TrainingSessionEntity();
        session.setId(UUID.randomUUID());
        session.setCoach(coach);
        session.setScheduleSeriesId(seriesId);
        session.setType(TrainingType.GROUP);
        session.setTitle("Group");
        session.setStartTime(OffsetDateTime.parse(at));
        session.setPricePerPersonKopecks(90050L);
        session.setDurationMinutes(60);
        session.setSheetProjectionPending(true);
        session.setAttendanceSheetSyncStatus(AttendanceSheetSyncStatus.NOT_SYNCED);
        return session;
    }

    private TrainingParticipantEntity mark(TrainingSessionEntity session, boolean paid, boolean attended) {
        var row = new TrainingParticipantEntity();
        row.setSession(session);
        row.setUser(pupil);
        row.setPaid(paid);
        row.setAttendanceStatus(attended ? AttendanceStatus.PRESENT : AttendanceStatus.ABSENT);
        return row;
    }
}
