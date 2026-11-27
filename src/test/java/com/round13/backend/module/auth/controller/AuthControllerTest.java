package com.round13.backend.module.auth.controller;

import com.round13.backend.exception.BusinessException;
import com.round13.backend.exception.ErrorCode;
import com.round13.backend.module.adminpanel.errorjournal.capture.CriticalErrorCaptureService;
import com.round13.backend.module.adminpanel.service.AdminPanelUserDetailsService;
import com.round13.backend.module.auth.dto.AuthTokensResponse;
import com.round13.backend.module.auth.dto.PhonePasswordLoginRequest;
import com.round13.backend.module.auth.service.AuthService;
import com.round13.backend.module.profile.service.ProfileAccessService;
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

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {
    @Autowired MockMvc mvc;
    @MockBean AuthService auth;
    @MockBean JwtService jwt;
    @MockBean UserRepository users;
    @MockBean ProfileAccessService profiles;
    @MockBean AdminPanelUserDetailsService panel;
    @MockBean CriticalErrorCaptureService errorCapture;

    @Test
    void phoneLoginIsPublicAndReturnsTokens() throws Exception {
        when(auth.loginByPhoneAndPassword(any(), anyString())).thenReturn(new AuthTokensResponse("access", "refresh"));

        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"phone\":\"+79393930920\",\"password\":\"existing-password\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.refreshToken").value("refresh"));
        verify(auth).loginByPhoneAndPassword(eq(new PhonePasswordLoginRequest("+79393930920", "existing-password")), anyString());
    }

    @Test
    void missingPasswordIsRejectedBeforeServiceCall() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"phone\":\"+79393930920\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(auth);
    }

    @Test
    void incorrectCredentialsReturnBusinessError() throws Exception {
        when(auth.loginByPhoneAndPassword(any(), anyString())).thenThrow(new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"phone\":\"+79393930920\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void refreshIsPublicAndDelegatesRotation() throws Exception {
        when(auth.refresh("old-refresh")).thenReturn(new AuthTokensResponse("new-access", "new-refresh"));
        mvc.perform(post("/api/auth/refresh").contentType("application/json")
                        .content("{\"refreshToken\":\"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-access"));
        verify(auth).refresh("old-refresh");
    }

    @Test
    @WithMockUser(username = "00000000-0000-0000-0000-000000000001")
    void logoutUsesTheAuthenticatedUser() throws Exception {
        mvc.perform(post("/api/auth/logout")).andExpect(status().isNoContent());
        verify(auth).logout(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    }
}
