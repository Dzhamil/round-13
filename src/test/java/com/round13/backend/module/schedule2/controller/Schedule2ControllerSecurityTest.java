package com.round13.backend.module.schedule2.controller;

import com.round13.backend.module.members.controller.TrainerRosterController;
import com.round13.backend.module.members.service.TrainerRosterService;

import com.round13.backend.domain.TrainingType;
import com.round13.backend.module.adminpanel.errorjournal.capture.CriticalErrorCaptureService;
import com.round13.backend.module.adminpanel.service.AdminPanelUserDetailsService;
import com.round13.backend.module.profile.service.ProfileAccessService;
import com.round13.backend.module.schedule2.dto.Schedule2Dtos.StudentTrainingSummary;
import com.round13.backend.module.schedule2.service.Schedule2Service;
import com.round13.backend.module.user.repo.UserRepository;
import com.round13.backend.security.JwtService;
import com.round13.backend.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({Schedule2Controller.class, TrainerRosterController.class})
@Import(SecurityConfig.class)
class Schedule2ControllerSecurityTest {
    private static final String STUDENT = "00000000-0000-0000-0000-000000000001";
    private static final String DATE = "2026-11-18";
    private static final String MINE = "/api/schedule2/my-trainings";
    private static final String TRAININGS = "/api/schedule2/trainings";

    @Autowired MockMvc mvc;
    @MockBean Schedule2Service service;
    @MockBean TrainerRosterService roster;
    @MockBean com.round13.backend.module.members.service.TrainerStudentRegistration studentRegistration;
    @MockBean ProfileAccessService profileAccess;
    @MockBean JwtService jwtService;
    @MockBean AdminPanelUserDetailsService adminPanelUsers;
    @MockBean UserRepository users;
    @MockBean CriticalErrorCaptureService errorCapture;

    @Test
    void calendarRequiresAuthentication() throws Exception {
        mvc.perform(get(MINE).param("from", DATE).param("to", DATE))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = STUDENT, roles = "ATHLETE")
    void calendarUsesAuthenticatedStudentAndReturnsOnlyCalendarFields() throws Exception {
        var date = LocalDate.parse(DATE);
        var start = OffsetDateTime.parse(DATE + "T18:00:00+03:00");
        var training = new StudentTrainingSummary(UUID.randomUUID(), "Training", TrainingType.GROUP,
                start, start.plusHours(1), "Europe/Moscow", "Gym", "Coach");
        when(service.listForStudent(UUID.fromString(STUDENT), date, date)).thenReturn(List.of(training));

        mvc.perform(get(MINE).param("from", DATE).param("to", DATE)
                        .param("studentId", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(training.id().toString()))
                .andExpect(jsonPath("$[0].trainerName").value("Coach"))
                .andExpect(jsonPath("$[0].trainerId").doesNotExist())
                .andExpect(jsonPath("$[0].participants").doesNotExist())
                .andExpect(jsonPath("$[0].participantsCount").doesNotExist())
                .andExpect(jsonPath("$[0].attendanceSheetSyncStatus").doesNotExist());
    }

    @Test
    @WithMockUser(username = STUDENT, roles = "ATHLETE")
    void studentCannotUseTrainerListDetailsOrCommands() throws Exception {
        var id = UUID.randomUUID();
        mvc.perform(get(TRAININGS).param("from", DATE).param("to", DATE))
                .andExpect(status().isForbidden());
        mvc.perform(get(TRAININGS + "/{id}", id)).andExpect(status().isForbidden());
        mvc.perform(post(TRAININGS)).andExpect(status().isForbidden());
        mvc.perform(put(TRAININGS + "/{id}/attendance", id)).andExpect(status().isForbidden());
        mvc.perform(post(TRAININGS + "/{id}/attendance/sync-to-sheets", id)).andExpect(status().isForbidden());
        mvc.perform(get("/api/trainer/students/schedule-roster")).andExpect(status().isForbidden());
        mvc.perform(post("/api/trainer/students/schedule-roster")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
        verifyNoInteractions(roster);
    }
}
