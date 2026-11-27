package com.round13.backend.module.auth.controller;

import com.round13.backend.module.auth.dto.AuthTokensResponse;
import com.round13.backend.module.auth.dto.PhonePasswordLoginRequest;
import com.round13.backend.module.auth.dto.RefreshRequest;
import com.round13.backend.module.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Аутентификация и авторизация")
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "Web-вход по телефону и паролю")
    @PostMapping("/login")
    public AuthTokensResponse phonePasswordLogin(@Valid @RequestBody PhonePasswordLoginRequest request, HttpServletRequest http) {
        return authService.loginByPhoneAndPassword(request, http.getRemoteAddr());
    }

    @Operation(summary = "Обновление access/refresh токенов")
    @PostMapping("/refresh")
    public AuthTokensResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.getRefreshToken());
    }

    @Operation(summary = "Выход пользователя")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(Authentication authentication) {
        authService.logout(UUID.fromString(authentication.getName()));
    }
}
