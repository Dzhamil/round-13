package com.round13.backend.module.sheets.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.schedule2.dto.Schedule2Dtos.*;
import com.round13.backend.module.schedule2.service.*;
import com.round13.backend.module.sheets.repo.GoogleSheetSpaceRepository;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import com.round13.backend.module.user.repo.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(showSql = false, properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Import({Schedule2Service.class, Schedule2QueryService.class, Schedule2AttendanceCommand.class,
        Schedule2TrainingAccess.class, TrainerRosterService.class, TrainerScheduleMirror.class,
        TrainerScheduleMirrorDelivery.class, GoogleSheetDataParser.class})
class TrainerScheduleSaveIntegrationTest {
    @Autowired Schedule2Service schedule;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired ProfileRepository profiles;
    @Autowired TrainingSessionRepository sessions;
    @Autowired TrainingParticipantRepository participants;
    @Autowired GoogleSheetSpaceRepository spaces;
    @Autowired JdbcTemplate jdbc;
    @MockBean GoogleSheetsGateway gateway;
    @MockBean UserTrainerLinkMapper linkMapper;
    @MockBean Schedule2TrainingCommand creation;
    @MockBean Schedule2WeeklyRecurrence recurrence;

    @Test
    void saveAutomaticallyMirrorsTheWholeCardAndRetainsCommittedMarksIfGoogleFails() {
        var trainer = user("COACH", "Тренер", true);
        var pupil = user("ATHLETE", "Ученик", false);
        var profile = new ProfileEntity(); profile.setUser(trainer);
        profile.setSurname("Иванов"); profile.setFirstName("Иван"); profiles.save(profile);
        var session = new TrainingSessionEntity(); session.setCoach(trainer); session.setTitle("Вечерняя группа");
        session.setType(TrainingType.GROUP); session.setStartTime(OffsetDateTime.parse("2026-11-23T18:00:00+03:00"));
        session.setDurationMinutes(90); session.setPricePerPersonKopecks(90050L); session.setLocation("Зал 2");
        session.setSchedule2Enabled(true); sessions.save(session);
        var participant = new TrainingParticipantEntity(); participant.setSession(session); participant.setUser(pupil);
        participants.save(participant);
        var space = new GoogleSheetSpaceEntity(); space.setDisplayName("Isolated fake workbook");
        space.setSpreadsheetUrl("https://example.invalid/sheet"); space.setSpreadsheetId("fake-test-book");
        space.setActive(true); spaces.saveAndFlush(space);
        when(gateway.readRows(any(), eq("'Тренеры'!A:Z"))).thenReturn(List.of(
                List.of("user_id", "Личный лист", "Активен"), List.of(trainer.getId().toString(), "Личный лист", "Да")));
        TestTransaction.flagForCommit(); TestTransaction.end();
        try {
            doAnswer(call -> {
                assertThat(jdbc.queryForObject("select paid from training_participants where id=?", Boolean.class, participant.getId())).isTrue();
                return null;
            }).when(gateway).writeTrainerSchedule(any(), eq("Личный лист"), any());
            var saved = schedule.applyAttendance(trainer.getId(), session.getId(), new AttendanceRequest(List.of(
                    new AttendanceItem(participant.getId(), AttendanceStatus.PRESENT, null, 0, true))));
            assertThat(saved.training().attendanceSheetSyncStatus()).isEqualTo(AttendanceSheetSyncStatus.SYNCED);
            var plans = ArgumentCaptor.forClass(TrainerScheduleSheetPlan.class);
            verify(gateway).writeTrainerSchedule(any(), eq("Личный лист"), plans.capture());
            var plan = plans.getValue();
            assertThat(plan.rows()).contains(List.of("", "Тренер", "", "Иванов Иван"),
                    List.of("", "Вид тренировки", "", "Групповая"), List.of("", "Длительность, мин", "", 90),
                    List.of("", "Место", "", "Зал 2"), List.of("", "Стоимость за человека, ₽", "", 900.5),
                    List.of("", "№", "Ученик", "23.11.2026 18:00–19:30 (МСК)", ""),
                    List.of("", 1, "Ученик", true, true));
            assertThat(plan.rows().get(plan.blocks().getFirst().firstRow()).get(1)).isEqualTo("Тренировка ID 1 · Вечерняя группа");

            doThrow(new IllegalStateException("Fake Google outage")).when(gateway).writeTrainerSchedule(any(), anyString(), any());
            var pending = schedule.applyAttendance(trainer.getId(), session.getId(), new AttendanceRequest(List.of(
                    new AttendanceItem(participant.getId(), AttendanceStatus.ABSENT, null, 1, false))));
            assertThat(pending.training().attendanceSheetSyncStatus()).isEqualTo(AttendanceSheetSyncStatus.NOT_SYNCED);
            assertThat(pending.participants()).singleElement().satisfies(person -> {
                assertThat(person.paid()).isFalse(); assertThat(person.attendanceStatus()).isEqualTo(AttendanceStatus.ABSENT);
            });
            doNothing().when(gateway).writeTrainerSchedule(any(), anyString(), any());
            var retried = schedule.syncAttendance(trainer.getId(), session.getId());
            assertThat(retried.training().attendanceSheetSyncStatus()).isEqualTo(AttendanceSheetSyncStatus.SYNCED);
            assertThat(retried.participants().getFirst().version()).isEqualTo(2);
            verify(gateway, times(3)).writeTrainerSchedule(any(), eq("Личный лист"), plans.capture());
            var last = plans.getValue();
            assertThat(last.links()).hasSize(1);
            assertThat(last.rows()).contains(List.of("", 1, "Ученик", false, false));
        } finally {
            jdbc.update("delete from training_participants where session_id=?", session.getId());
            jdbc.update("delete from training_sessions where id=?", session.getId());
            jdbc.update("delete from google_sheet_spaces where id=?", space.getId());
            jdbc.update("delete from profiles where user_id=?", trainer.getId());
            jdbc.update("delete from users where id in (?,?)", trainer.getId(), pupil.getId());
        }
    }

    private UserEntity user(String role, String name, boolean trainer) {
        var authority = roles.findByCode(role).orElseGet(() -> { var value = new RoleEntity(); value.setCode(role); return roles.save(value); });
        var user = new UserEntity(); user.setNickname(name); user.setRole(authority);
        user.setStatus(UserStatus.ACTIVE); user.setTrainer(trainer); return users.save(user);
    }
}
