package com.round13.backend.module.auth.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/password-recovery")
@RequiredArgsConstructor
public class PasswordRecoveryController {
    public record Request(@NotBlank String phone, @NotNull UUID trainerId) {}
    public record Complete(@NotBlank String phone, @NotBlank @Size(max = 64) String temporaryPassword,
                           @NotBlank @Size(min = 8, max = 72) String password, @NotBlank String passwordConfirmation) {}
    private final PasswordRecoveryService recovery;
    private final TrainerAccessService trainers;

    @GetMapping("/trainers")
    public List<TrainerAccessService.Trainer> trainers() { return trainers.activeTrainers(); }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void request(@Valid @RequestBody Request request, HttpServletRequest http) {
        recovery.request(request.phone(), request.trainerId(), http.getRemoteAddr());
    }

    @PostMapping("/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@Valid @RequestBody Complete request, HttpServletRequest http) {
        recovery.complete(request.phone(), request.temporaryPassword(), request.password(), request.passwordConfirmation(), http.getRemoteAddr());
    }
}
