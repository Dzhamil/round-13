package com.round13.backend.module.members.service;

import com.round13.backend.domain.*;
import com.round13.backend.module.members.mapper.UserTrainerLinkMapper;
import com.round13.backend.module.members.repo.UserTrainerLinkRepository;
import com.round13.backend.module.profile.repo.ProfileRepository;
import com.round13.backend.module.user.repo.UserRepository;
import org.junit.jupiter.api.Test;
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
    private final TrainerRosterService roster = new TrainerRosterService(users, links, mock(ProfileRepository.class), mapper);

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
