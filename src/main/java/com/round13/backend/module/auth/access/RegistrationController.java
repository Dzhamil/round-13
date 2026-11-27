package com.round13.backend.module.auth.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/registration")
@RequiredArgsConstructor
public class RegistrationController {
    public record Register(@NotBlank String phone, @NotBlank @Size(min = 8, max = 72) String password,
                           @NotBlank String passwordConfirmation, @NotBlank @Size(max = 128) String surname,
                           @NotBlank @Size(max = 128) String firstName, @NotBlank @Size(max = 128) String patronymic) {}
    public record Selection(@NotNull UUID trainerId) {}
    private final WebAccessService access;
    private final TrainerAccessService trainers;

    @PostMapping
    public WebAccessService.Started register(@Valid @RequestBody Register request, HttpServletRequest http) {
        return access.register(new WebAccessService.Start(request.phone(), request.password(), request.passwordConfirmation(),
                request.surname(), request.firstName(), request.patronymic()), http.getRemoteAddr());
    }

    @GetMapping
    public WebAccessService.View status(@RequestHeader("X-Registration-Token") String token) { return access.status(token); }

    @GetMapping("/trainers")
    public List<TrainerAccessService.Trainer> trainers(@RequestHeader("X-Registration-Token") String token) {
        return trainers.trainers(token);
    }

    @PostMapping("/trainer")
    public WebAccessService.View select(@RequestHeader("X-Registration-Token") String token,
                                       @Valid @RequestBody Selection request) {
        trainers.assign(token, request.trainerId());
        return access.status(token);
    }
}
