package com.round13.backend.module.auth.controller;

import com.round13.backend.module.auth.dto.FirstPasswordRequest;
import com.round13.backend.module.auth.service.FirstPasswordService;
import com.round13.backend.module.profile.dto.SetWebPasswordRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Local migration flow; public deployment requires phone-ownership verification first. */
@RestController
@RequestMapping("/api/auth/first-password")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.auth.first-password.enabled", havingValue = "true")
public class FirstPasswordController {
    private final FirstPasswordService passwords;

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setFirstPassword(@Valid @RequestBody FirstPasswordRequest request) {
        passwords.setFirstPassword(request.phone(), new SetWebPasswordRequest(request.password(), request.passwordConfirmation()));
    }
}
