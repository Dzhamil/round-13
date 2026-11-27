package com.round13.backend.module.members.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrainerRosterServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final UserTrainerLinkRepository links = mock(UserTrainerLinkRepository.class);
    private final UserTrainerLinkMapper mapper = mock(UserTrainerLinkMapper.class);
    private final ProfileRepository profiles = mock(ProfileRepository.class);
    private final TrainerRosterService roster = new TrainerRosterService(users, links, profiles, mapper);

    @Test
    void profileNameTakesPriorityOverPhoneAndNickname() {
        var student = user("ATHLETE");
        student.setPhone("+79991234567");
        student.setNickname("boxer");
        var profile = new ProfileEntity();
        profile.setUser(student);
        profile.setSurname(" Иванов ");
        profile.setFirstName(" Иван ");
        profile.setPatronymic(" Иванович ");
        profile.setFullName("Прежнее имя");
        when(profiles.findByUserIdIn(List.of(student.getId()))).thenReturn(List.of(profile));

        assertThat(listStudent(student).name()).isEqualTo("Иванов Иван Иванович");
    }

    @Test
    void legacyDisplayNameDoesNotReplaceMissingFioFields() {
        var student = user("ATHLETE");
        student.setPhone("+79991234567");
        student.setNickname("boxer");
        var profile = new ProfileEntity();
        profile.setUser(student);
        profile.setFullName("boxer");
        when(profiles.findByUserIdIn(List.of(student.getId()))).thenReturn(List.of(profile));

        assertThat(listStudent(student).name()).isEqualTo("+79991234567 boxer");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void missingProfileNameShowsPhoneThenNickname(String missingName) {
        var student = user("ATHLETE");
        student.setPhone(" +79991234567 ");
        student.setNickname(" boxer ");
        var profile = new ProfileEntity();
        profile.setUser(student);
        profile.setSurname(missingName);
        profile.setFirstName(missingName);
        profile.setPatronymic(missingName);
        profile.setFullName(missingName);
        when(profiles.findByUserIdIn(List.of(student.getId()))).thenReturn(List.of(profile));

        assertThat(listStudent(student).name()).isEqualTo("+79991234567 boxer");
    }

    @Test
    void missingProfileShowsPhoneThenNickname() {
        var student = user("ATHLETE");
        student.setPhone("+79991234567");
        student.setNickname("boxer");

        assertThat(listStudent(student).name()).isEqualTo("+79991234567 boxer");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void missingNicknameShowsOnlyPhone(String nickname) {
        var student = user("ATHLETE");
        student.setPhone("+79991234567");
        student.setNickname(nickname);

        assertThat(listStudent(student).name()).isEqualTo("+79991234567");
    }

    private TrainerRosterService.Person listStudent(UserEntity student) {
        var coach = user("COACH");
        when(users.findByIdWithRole(coach.getId())).thenReturn(Optional.of(coach));
        when(users.findAllWithRole()).thenReturn(List.of(coach, student));
        return roster.list(coach.getId()).getFirst();
    }

    @Test
    void addsOnlyNewSelectionsForCurrentTrainer() {
        var coach = user("COACH");
        var current = user("ATHLETE");
        var added = user("ATHLETE");
        when(users.findByIdForUpdate(coach.getId())).thenReturn(Optional.of(coach));
        when(users.findByIdInWithRole(anyList())).thenReturn(List.of(current, added));
        when(users.findAllWithRole()).thenReturn(List.of(coach, current, added));
        when(links.findStudentIds(coach.getId())).thenReturn(List.of(current.getId()), List.of(current.getId(), added.getId()));
        var newLink = new UserTrainerLinkEntity();
        when(mapper.create(coach.getId(), added.getId())).thenReturn(newLink);

        assertThat(roster.add(coach.getId(), List.of(current.getId(), added.getId(), added.getId())))
                .hasSize(2).allMatch(TrainerRosterService.Person::linked);
        verify(mapper, never()).create(coach.getId(), current.getId());
        verify(links).saveAll(List.of(newLink));
    }

    @Test
    void selectionCannotUseAnotherTrainersPupilOrABlockedUser() {
        var coach = user("COACH");
        var student = user("ATHLETE");
        assertThatThrownBy(() -> roster.trainingStudents(coach.getId(), List.of(student.getId())))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("своего списка");
        student.setStatus(UserStatus.BLOCKED);
        when(links.findStudentIds(coach.getId())).thenReturn(List.of(student.getId()));
        when(users.findByIdInWithRole(List.of(student.getId()))).thenReturn(List.of(student));
        assertThatThrownBy(() -> roster.trainingStudents(coach.getId(), List.of(student.getId())))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("недоступный ученик");
    }

    private UserEntity user(String code) {
        var role = new RoleEntity(); role.setCode(code);
        var user = new UserEntity(); user.setId(UUID.randomUUID()); user.setRole(role);
        user.setStatus(UserStatus.ACTIVE); user.setNickname(code);
        return user;
    }
}
