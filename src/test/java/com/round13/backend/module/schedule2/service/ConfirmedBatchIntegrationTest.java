package com.round13.backend.module.schedule2.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.info.repo.TrainingSessionRepository;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.members.service.TrainerRosterService;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.schedule2.dto.Schedule2Dtos.*;
import com.round13.backend.module.sheets.service.TrainerScheduleMirrorDelivery;
import com.round13.backend.module.training.repo.TrainingParticipantRepository;
import com.round13.backend.module.user.repo.*;
import com.round13.backend.module.verification.dto.VerificationDtos.*;
import com.round13.backend.module.verification.repo.StudentVerificationRequestRepository;
import com.round13.backend.module.verification.service.StudentVerificationService;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true", "logging.level.org.hibernate.stat=OFF",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"})
@Import({Schedule2Service.class, Schedule2QueryService.class, Schedule2AttendanceCommand.class,
        Schedule2TrainingAccess.class, Schedule2TrainingCommand.class, Schedule2WeeklyRecurrence.class, TrainerRosterService.class,
        StudentVerificationService.class})
class ConfirmedBatchIntegrationTest {
    @Autowired EntityManager em;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired ProfileRepository profiles;
    @Autowired TrainingSessionRepository sessions;
    @Autowired TrainingParticipantRepository participants;
    @Autowired Schedule2Service schedule;
    @Autowired Schedule2WeeklyRecurrence recurrence;
    @Autowired StudentVerificationService verification;
    @Autowired StudentVerificationRequestRepository requests;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserTrainerLinkRepository links;
    @MockBean UserTrainerLinkMapper mapper;
    @MockBean TrainerScheduleMirrorDelivery attendanceDelivery;

    @ParameterizedTest @ValueSource(ints = {1, 10, 100})
    void coldScheduleListAndDetailHaveBoundedSelects(int size) {
        var coach = user("COACH"); UUID coachId = coach.getId();
        var students = new ArrayList<UserEntity>();
        for (int i = 0; i < size; i++) students.add(user("ATHLETE"));
        UUID detailId = null;
        for (int i = 0; i < size; i++) {
            var session = new TrainingSessionEntity(); session.setTitle("Batch"); session.setCoach(coach);
            session.setType(TrainingType.GROUP); session.setStartTime(OffsetDateTime.now()); session.setDurationMinutes(60);
            session.setSchedule2Enabled(true); sessions.save(session);
            if (i == 0) { detailId = session.getId(); for (var student : students) {
                var participant = new TrainingParticipantEntity(); participant.setSession(session); participant.setUser(student); participants.save(participant);
            } }
        }
        em.flush(); em.clear(); var statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics(); statistics.clear();
        assertThat(schedule.list(coachId, LocalDate.now().minusDays(1), LocalDate.now().plusDays(1))).hasSize(size);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(4);
        em.clear(); statistics.clear();
        assertThat(schedule.detail(coachId, detailId).participants()).hasSize(size);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    }

    @Test void duplicateSubmissionUsesOneDatabaseRowAndRetainsBothSnapshots() {
        var student = user("ATHLETE"); var trainer = user("COACH"); em.flush(); em.clear();
        var result = verification.submit(student.getId(), new SubmitRequest(List.of(
                new Selection(trainer.getId(), Set.of("GROUP")), new Selection(trainer.getId(), Set.of("PERSONAL")))));
        em.flush(); em.clear();
        assertThat(result.getFirst().id()).isEqualTo(result.getLast().id()).isNotNull();
        assertThat(result.getFirst().createdAt()).isNotNull();
        assertThat(result.getFirst().trainingTypes()).containsExactly("GROUP");
        assertThat(result.getLast().trainingTypes()).containsExactly("PERSONAL");
        assertThat(requests.findByStudentIdOrderByCreatedAtDesc(student.getId())).singleElement()
                .satisfies(r -> assertThat(r.getTrainingTypes()).isEqualTo("PERSONAL"));
    }

    @Test
    void studentCalendarReturnsOnlyActiveSchedule2SessionsTheyAttend() {
        var coach = user("COACH");
        var anotherCoach = user("COACH");
        var student = user("ATHLETE");
        var otherStudent = user("ATHLETE");
        var day = LocalDate.of(2026, 11, 18);
        var midnight = day.atStartOfDay(ZoneId.of("Europe/Moscow")).toOffsetDateTime();
        var early = trainingWithParticipant(anotherCoach, student, midnight, true, true);
        var group = trainingWithParticipant(coach, student, midnight.plusHours(18), true, true);
        addParticipant(group, otherStudent);
        var other = trainingWithParticipant(coach, otherStudent, midnight.plusHours(20), true, true);
        trainingWithParticipant(coach, student, midnight.plusHours(1), false, true);
        trainingWithParticipant(coach, student, midnight.plusHours(2), true, false);
        trainingWithParticipant(coach, student, midnight.minusSeconds(1), true, true);
        trainingWithParticipant(coach, student, midnight.plusDays(1), true, true);
        em.flush();
        em.clear();

        var statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        assertThat(schedule.listForStudent(student.getId(), day, day))
                .extracting(StudentTrainingSummary::id).containsExactly(early.getId(), group.getId());
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
        assertThat(schedule.listForStudent(otherStudent.getId(), day, day))
                .extracting(StudentTrainingSummary::id).containsExactly(group.getId(), other.getId());
        assertThat(schedule.listForStudent(UUID.randomUUID(), day, day)).isEmpty();
    }

    private TrainingSessionEntity trainingWithParticipant(UserEntity coach, UserEntity participant,
            OffsetDateTime start, boolean enabled, boolean active) {
        var training = new TrainingSessionEntity();
        training.setTitle("Calendar session");
        training.setCoach(coach);
        training.setType(TrainingType.GROUP);
        training.setStartTime(start);
        training.setDurationMinutes(60);
        training.setSchedule2Enabled(enabled);
        training.setScheduleActive(active);
        sessions.save(training);
        addParticipant(training, participant);
        return training;
    }

    private void addParticipant(TrainingSessionEntity training, UserEntity user) {
        var participant = new TrainingParticipantEntity();
        participant.setSession(training);
        participant.setUser(user);
        participants.save(participant);
    }

    @Test void batchedTrainerOptionsPreserveCurrentDeletedUserFilters() {
        var visible = user("COACH");
        var deleted = user("COACH"); deleted.setStatus(UserStatus.DELETED);
        var permanentlyDeleted = user("COACH"); permanentlyDeleted.setPermanentlyDeleted(true);
        em.flush(); em.clear();

        assertThat(verification.trainers()).extracting(TrainerOption::id).containsExactly(visible.getId());
        assertThat(users.findUserProfileBundle(deleted.getId())).isEmpty();
        assertThat(users.findUserProfileBundle(permanentlyDeleted.getId())).isEmpty();
    }

    @Test void lateMissingStudentRollsBackCreation() {
        var coach = user("COACH"); var student = user("ATHLETE");
        link(coach, student);
        TestTransaction.flagForCommit(); TestTransaction.end();
        try {
            assertThatThrownBy(() -> schedule.create(coach.getId(), creation("rollback-marker", List.of(student.getId(), UUID.randomUUID()), false)))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
            assertThat(jdbc.queryForObject("select count(*) from training_sessions where title='rollback-marker'", Long.class)).isZero();
        } finally { cleanup(List.of(coach, student)); }
    }

    @Test void lateAttendanceConflictRollsBackEarlierParticipant() {
        var coach = user("COACH"); var first = user("ATHLETE"); var second = user("ATHLETE");
        link(coach, first); link(coach, second);
        TestTransaction.flagForCommit(); TestTransaction.end();
        var detail = schedule.create(coach.getId(), creation("conflict", List.of(first.getId(), second.getId()), false));
        var one = detail.participants().getFirst(); var two = detail.participants().getLast();
        try {
            assertThatThrownBy(() -> schedule.applyAttendance(coach.getId(), detail.training().id(), new AttendanceRequest(List.of(
                    new AttendanceItem(one.participationId(), AttendanceStatus.PRESENT, "changed", one.version(), true),
                    new AttendanceItem(two.participationId(), AttendanceStatus.PRESENT, null, two.version() + 1)))))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
            assertThat(jdbc.queryForObject("select attendance_version from training_participants where id=?", Long.class, one.participationId())).isZero();
            assertThat(jdbc.queryForObject("select attendance_status from training_participants where id=?", String.class, one.participationId())).isEqualTo("ABSENT");
            assertThat(jdbc.queryForObject("select paid from training_participants where id=?", Boolean.class, one.participationId())).isFalse();
            var confirmed = schedule.applyAttendance(coach.getId(), detail.training().id(), new AttendanceRequest(List.of(
                    new AttendanceItem(one.participationId(), AttendanceStatus.PRESENT, null, one.version(), true),
                    new AttendanceItem(two.participationId(), AttendanceStatus.ABSENT, null, two.version(), false))));
            assertThat(confirmed.training().sheetProjectionPending()).isTrue();
            assertThat(confirmed.participants()).filteredOn(p -> p.participationId().equals(one.participationId()))
                    .singleElement().satisfies(p -> { assertThat(p.paid()).isTrue(); assertThat(p.attendanceStatus()).isEqualTo(AttendanceStatus.PRESENT); });
        } finally {
            cleanup(List.of(coach, first, second));
        }
    }

    @Test void weeklyCreationIsIdempotentAndKeepsPricePerStudent() {
        var coach = user("COACH"); var student = user("ATHLETE"); link(coach, student);
        var request = creation("series", List.of(student.getId()), true);
        TestTransaction.flagForCommit(); TestTransaction.end();
        try {
            var detail = schedule.create(coach.getId(), request);
            assertThat(detail.training().pricePerPersonKopecks()).isEqualTo(90000L);
            assertThat(detail.training().sheetProjectionPending()).isTrue();
            assertThat(schedule.create(coach.getId(), request).training().id()).isEqualTo(detail.training().id());
            assertThat(sessions.findByCoach_IdAndScheduleSeriesIdOrderByStartTimeAsc(coach.getId(), request.requestId())).hasSize(6);
            var future = request.start().toLocalDate().plusYears(2);
            assertThat(recurrence.extendTrainer(coach.getId(), future, future.plusDays(28))).isTrue();
            assertThat(recurrence.extendTrainer(coach.getId(), future, future.plusDays(28))).isFalse();
            assertThat(schedule.listForStudent(student.getId(), future, future.plusDays(28))).isNotEmpty();
            assertThat(sessions.findByCoach_IdAndScheduleSeriesIdOrderByStartTimeAsc(coach.getId(), request.requestId()))
                    .filteredOn(TrainingSessionEntity::isWeeklyRepeatAnchor).hasSize(1);
        } finally { cleanup(List.of(coach, student)); }
    }

    private CreateTrainingRequest creation(String title, List<UUID> ids, boolean repeatWeekly) {
        return new CreateTrainingRequest(UUID.randomUUID(), title, TrainingType.GROUP,
                LocalDate.now(ZoneId.of("Europe/Moscow")).plusDays(1).atTime(18, 0), repeatWeekly, 60, 90000L, ids);
    }

    private void link(UserEntity coach, UserEntity student) {
        var link = new UserTrainerLinkEntity(); link.setTrainerId(coach.getId()); link.setStudentId(student.getId()); links.save(link);
    }

    private void cleanup(List<UserEntity> people) {
        for (var user : people) {
            jdbc.update("delete from training_participants where session_id in (select id from training_sessions where coach_user_id=?)", user.getId());
            jdbc.update("delete from training_sessions where coach_user_id=?", user.getId());
            jdbc.update("delete from user_trainer_links where trainer_id=? or student_id=?", user.getId(), user.getId());
            jdbc.update("delete from profiles where user_id=?", user.getId());
            jdbc.update("delete from users where id=?", user.getId());
        }
    }

    UserEntity user(String code) {
        var role = roles.findByCode(code).orElseGet(() -> { var r = new RoleEntity(); r.setCode(code); return roles.save(r); });
        var user = new UserEntity(); user.setRole(role); user.setStatus(UserStatus.ACTIVE); user.setNickname(UUID.randomUUID().toString()); user = users.save(user);
        var profile = new ProfileEntity(); profile.setUser(user); profile.setSurname("Last"); profile.setFirstName("First"); profiles.save(profile);
        return user;
    }
}
